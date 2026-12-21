package workspace;

import com.fasterxml.jackson.databind.*;
import com.sun.net.httpserver.HttpServer;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import okhttp3.*;

/** OAuth for installed applications: browser, PKCE, loopback and state. */
final class CloudOAuth {
 enum Provider { GOOGLE("Google", "Google Диск"), YANDEX("Яндекс ID", "Яндекс Диск"); final String identity,disk; Provider(String i,String d){identity=i;disk=d;} }
 enum Purpose { IDENTITY, DRIVE }
 record Config(Provider provider,Purpose purpose,String clientId,String clientSecret,int port){
  static Config load(Provider provider,Purpose purpose){
   String base="ORBITA_"+provider.name()+"_",prefix=base+(purpose==Purpose.DRIVE?"DRIVE_":"");
   Properties packaged=packagedClients(),local=localClients();
   // A distributed JAR must use its own complete registration, regardless of
   // developer environment variables or another project's local properties.
   var resource=CloudOAuth.class.getResource("/workspace/oauth-desktop.properties");
   if(resource!=null&&"jar".equals(resource.getProtocol())){
    for(String candidate:List.of(prefix,base)){
     String packagedId=packaged.getProperty(candidate+"CLIENT_ID","").strip();
     String packagedSecret=packaged.getProperty(candidate+"CLIENT_SECRET","").strip();
     Config bundled=new Config(provider,purpose,packagedId,packagedSecret,provider==Provider.GOOGLE?0:53682);
     if(bundled.configured()&&(provider!=Provider.GOOGLE||!packagedSecret.isBlank()))return bundled;
    }
   }
   String id=env(prefix+"CLIENT_ID"),secret=env(prefix+"CLIENT_SECRET");
   if(id.isBlank()){id=env(base+"CLIENT_ID");secret=env(base+"CLIENT_SECRET");}
   if(id.isBlank()&&provider==Provider.GOOGLE){String file=env("ORBITA_GOOGLE_CLIENT_JSON");if(!file.isBlank())try{var installed=JSON.readTree(java.nio.file.Path.of(file).toFile()).path("installed");id=installed.path("client_id").asText("");secret=installed.path("client_secret").asText("");}catch(IOException|RuntimeException e){/* Fall back to the local desktop registration. */}}
   if(id.isBlank()){
    id=local.getProperty(prefix+"CLIENT_ID","");secret=local.getProperty(prefix+"CLIENT_SECRET","");
    if(id.isBlank()){id=local.getProperty(base+"CLIENT_ID","");secret=local.getProperty(base+"CLIENT_SECRET","");}
   }
   if(id.isBlank()){id=packaged.getProperty(prefix+"CLIENT_ID","");secret=packaged.getProperty(prefix+"CLIENT_SECRET","");}
   if(id.isBlank()){id=packaged.getProperty(base+"CLIENT_ID","");secret=packaged.getProperty(base+"CLIENT_SECRET","");}
   if(provider==Provider.GOOGLE&&secret.isBlank()&&!id.isBlank()){
    // An IDE resource or environment variable may contain only the public client ID.
    // Never combine a client ID with the secret of a different desktop registration.
    for(Properties source:List.of(local,packaged)){
     for(String candidate:List.of(prefix,base)){
      if(id.strip().equals(source.getProperty(candidate+"CLIENT_ID","").strip())){
       secret=source.getProperty(candidate+"CLIENT_SECRET","").strip();
       if(!secret.isBlank())break;
      }
     }
     if(!secret.isBlank())break;
    }
    if(secret.isBlank())secret=GoogleDesktopRegistration.lookup(id.strip());
   }
   return new Config(provider,purpose,id.strip(),secret.strip(),provider==Provider.GOOGLE?0:53682);
  }
  static Properties packagedClients(){Properties result=new Properties();try(InputStream input=CloudOAuth.class.getResourceAsStream("/workspace/oauth-desktop.properties")){if(input!=null)result.load(input);}catch(IOException e){throw new UncheckedIOException("Не удалось прочитать конфигурацию OAuth",e);}return result;}
  private static Properties localClients(){
   Properties result=new Properties();String configured=env("ORBITA_OAUTH_CONFIG");
   if(Boolean.getBoolean("orbita.verifyPackage"))return result;
   // IDE builds may bypass Gradle processResources. Use the same developer-only
   // configuration location as Gradle, never require end users to select a file.
   if(configured.isBlank())configured="orbita-oauth.properties";
   try{var path=java.nio.file.Path.of(configured);
    if(java.nio.file.Files.isRegularFile(path)&&java.nio.file.Files.size(path)<=65536)
     try(var in=java.nio.file.Files.newInputStream(path)){result.load(in);}
   }catch(IOException|RuntimeException e){/* Do not print paths or credentials; readiness is checked before authorization. */}
   return result;
  }
  private static String env(String k){String value=System.getenv(k);return value==null||value.isBlank()?System.getProperty(k,"").strip():value.strip();}
  // Public desktop clients can start PKCE with just the client ID. A complete
  // packaged pair still takes precedence, and a matching local secret is retained.
  boolean configured(){return !clientId.isBlank();}
  String configurationMessage(){return "В этой сборке не настроен вход через "+provider.identity+". Обновите Орбиту или сообщите об ошибке разработчику.";}
  String scope(){return provider==Provider.GOOGLE?(purpose==Purpose.IDENTITY?"openid profile email":"openid profile email https://www.googleapis.com/auth/drive"):(purpose==Purpose.IDENTITY?"login:info":"login:info login:email cloud_api:disk.read cloud_api:disk.write cloud_api:disk.info");}
  @Override public String toString(){return provider+" "+purpose;}
 }
 record Token(String access,String refresh,long expires,String scope){boolean expired(){return System.currentTimeMillis()+60000>=expires;} @Override public String toString(){return "OAuth token [redacted]";}}
 record Identity(String id,String name){}
 static final ObjectMapper JSON=new ObjectMapper();
 static final OkHttpClient HTTP=new OkHttpClient.Builder().connectTimeout(15,TimeUnit.SECONDS).readTimeout(45,TimeUnit.SECONDS).writeTimeout(45,TimeUnit.SECONDS).callTimeout(10,TimeUnit.MINUTES).followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).build();
 static String random(){byte[] b=new byte[32];new SecureRandom().nextBytes(b);return Base64.getUrlEncoder().withoutPadding().encodeToString(b);}
 static String challenge(String verifier){try{return Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));}catch(NoSuchAlgorithmException e){throw new AssertionError(e);}}
 static String enc(String s){return URLEncoder.encode(s,StandardCharsets.UTF_8);}
 static String query(Map<String,String> p){return p.entrySet().stream().map(e->enc(e.getKey())+"="+enc(e.getValue())).collect(java.util.stream.Collectors.joining("&"));}
 static Map<String,String> parse(String q)throws IOException{Map<String,String> out=new HashMap<>();if(q==null)return out;try{for(String s:q.split("&")){String[] a=s.split("=",2);if(a.length==2&&out.putIfAbsent(URLDecoder.decode(a[0],StandardCharsets.UTF_8),URLDecoder.decode(a[1],StandardCharsets.UTF_8))!=null)throw new IOException("Повтор параметра OAuth");}}catch(IllegalArgumentException ex){throw new IOException("Некорректный ответ OAuth");}return out;}
 static final class AuthorizationFailure extends IOException{AuthorizationFailure(String message){super(message);}}
 static String code(Map<String,String> q,String state)throws IOException{
  if(!MessageDigest.isEqual(state.getBytes(StandardCharsets.UTF_8),q.getOrDefault("state","").getBytes(StandardCharsets.UTF_8)))throw new IOException("Неверное состояние OAuth");
  if(q.containsKey("error"))throw new AuthorizationFailure(switch(q.get("error")){
   case "invalid_scope"->"Сервис не разрешает один из запрошенных доступов (invalid_scope). Проверьте регистрацию приложения OAuth.";
   case "access_denied"->"Доступ не предоставлен.";
   default->"Сервис отклонил авторизацию. Повторите вход.";
  });
  String code=q.get("code");if(code==null||code.isBlank()||code.length()>8192)throw new IOException("Не получен код OAuth");return code;
 }
 static Token authorize(Config c,Consumer<String> open)throws Exception{return authorize(c,open,()->false);}
 static Token authorize(Config c,Consumer<String> open,java.util.function.BooleanSupplier cancelled)throws Exception{
  checkCancelled(cancelled);
  if(!c.configured())throw new IOException(c.configurationMessage());
  String verifier=random(),state=random();CompletableFuture<String> result=new CompletableFuture<>();HttpServer callback=HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"),c.port),0);var executor=Executors.newVirtualThreadPerTaskExecutor();callback.setExecutor(executor);
  callback.createContext("/orbita/oauth", exchange->{
   boolean accepted=false;String value=null;IOException providerError=null;
   try(exchange){
    try{
     if(!exchange.getRequestMethod().equals("GET")||!exchange.getRequestURI().getPath().equals("/orbita/oauth"))throw new IOException();
     var p=parse(exchange.getRequestURI().getRawQuery());if(!state.equals(p.get("state")))throw new IOException();
     try{value=code(p,state);accepted=true;}catch(IOException e){providerError=e;}
    }catch(Exception ignored){}
    String message=accepted?"Орбита получила ответ. Вернитесь в приложение, чтобы проверить результат входа.":
      providerError instanceof AuthorizationFailure?providerError.getMessage():"Вход не завершён. Вернитесь в Орбиту и повторите попытку.";
    byte[] b=message.getBytes(StandardCharsets.UTF_8);
    exchange.getResponseHeaders().set("Content-Type","text/plain; charset=UTF-8");exchange.getResponseHeaders().set("Cache-Control","no-store");
    exchange.sendResponseHeaders(accepted?200:400,b.length);
    try(var body=exchange.getResponseBody()){body.write(b);}
   }finally{
    // Do not stop the loopback server until the response is sent and closed.
    if(accepted)result.complete(value);else if(providerError!=null)result.completeExceptionally(providerError);
   }
  });
  callback.start();String redirect="http://127.0.0.1:"+callback.getAddress().getPort()+"/orbita/oauth";
  try{Map<String,String> p=new LinkedHashMap<>(Map.of("client_id",c.clientId,"redirect_uri",redirect,"response_type","code","scope",c.scope(),"state",state,"code_challenge",challenge(verifier),"code_challenge_method","S256"));if(c.provider==Provider.GOOGLE){p.put("access_type","offline");p.put("prompt","consent select_account");}else p.put("force_confirm","yes");open.accept((c.provider==Provider.GOOGLE?"https://accounts.google.com/o/oauth2/v2/auth":"https://oauth.yandex.ru/authorize")+"?"+query(p));String code=awaitCode(result,cancelled);checkCancelled(cancelled);Token token=token(c,Map.of("grant_type","authorization_code","code",code,"code_verifier",verifier,"redirect_uri",redirect),"");checkCancelled(cancelled);return token;}finally{callback.stop(0);executor.shutdownNow();}
 }
 static void checkCancelled(java.util.function.BooleanSupplier cancelled)throws InterruptedIOException{if(cancelled.getAsBoolean()||Thread.currentThread().isInterrupted())throw new InterruptedIOException("Авторизация отменена");}
 private static String awaitCode(CompletableFuture<String> result,java.util.function.BooleanSupplier cancelled)throws Exception{
  long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(180);
  while(true){checkCancelled(cancelled);long remaining=end-System.nanoTime();if(remaining<=0)throw new IOException("Время ожидания авторизации истекло");
   try{return result.get(Math.min(remaining,TimeUnit.MILLISECONDS.toNanos(200)),TimeUnit.NANOSECONDS);}catch(TimeoutException ex){/* poll cancellation */}catch(ExecutionException ex){if(ex.getCause() instanceof IOException io)throw io;throw ex;}}
 }
 static Token refresh(Config c,Token old)throws IOException{if(old.refresh.isBlank())throw new IOException("Подключите аккаунт повторно");return token(c,Map.of("grant_type","refresh_token","refresh_token",old.refresh),old.refresh);}
 private static Token token(Config c,Map<String,String> values,String fallback)throws IOException{
  if(!c.configured())throw new IOException(c.configurationMessage());
  FormBody form=tokenForm(c,values);
  String endpoint=c.provider==Provider.GOOGLE?"https://oauth2.googleapis.com/token":"https://oauth.yandex.ru/token";
  Request request=new Request.Builder().url(endpoint).post(form).build();
  Call call=HTTP.newCall(request);DownloadCenter.stream(call::cancel);
  JsonNode j;
  try(Response r=call.execute()){
   if(!r.isSuccessful()){
    String code="";
    try{byte[] body=r.body().byteStream().readNBytes(8193);if(body.length<=8192)code=JSON.readTree(body).path("error").asText("");}catch(Exception ignored){}
    throw tokenFailure(c.provider,r.code(),code);
   }
   j=bodyJson(r);
  }
  String access=j.path("access_token").asText("");if(access.isBlank())throw new IOException("OAuth: не получен токен");
  return new Token(access,j.path("refresh_token").asText(fallback),System.currentTimeMillis()+Math.clamp(j.path("expires_in").asLong(3600),60,31536000)*1000,j.path("scope").asText(c.scope()));
 }
 /** Yandex supports public desktop clients with PKCE. A rotated secret must not
  * prevent a new sign-in. Keep the optional secret for refresh requests only. */
 static FormBody tokenForm(Config c,Map<String,String> values){
  FormBody.Builder form=new FormBody.Builder();values.forEach(form::add);form.add("client_id",c.clientId);
  boolean publicYandexCode=c.provider==Provider.YANDEX&&"authorization_code".equals(values.get("grant_type"))
      &&!values.getOrDefault("code_verifier","").isBlank();
  if(!publicYandexCode&&!c.clientSecret.isBlank())form.add("client_secret",c.clientSecret);
  return form.build();
 }
 static final class TokenFailure extends IOException{TokenFailure(String message){super(message);}}
 static TokenFailure tokenFailure(Provider provider,int status,String code){
  String detail=switch(code){
   case "invalid_client","unauthorized_client"->"регистрация приложения не принята. Проверьте конфигурацию OAuth и разрешения приложения.";
   case "invalid_grant"->"код или сохранённая сессия недействительны. Повторите вход.";
   case "invalid_scope"->"приложению не разрешён запрошенный доступ.";
   case "access_denied","admin_policy_enforced"->"доступ отклонён пользователем или администратором аккаунта.";
   case "redirect_uri_mismatch"->"адрес возврата не разрешён регистрацией приложения.";
   default->"проверьте регистрацию приложения, разрешения и повторите вход.";
  };
  return new TokenFailure(provider.identity+": обмен кода OAuth (HTTP "+status+"): "+detail);
 }
 static Identity identity(Config c,Token token)throws IOException{JsonNode j=json(auth(c.provider,token,c.provider==Provider.GOOGLE?"https://openidconnect.googleapis.com/v1/userinfo":"https://login.yandex.ru/info?format=json").build());String id=j.path(c.provider==Provider.GOOGLE?"sub":"id").asText("");if(id.isBlank()||id.length()>256)throw new IOException("OAuth: не получен идентификатор аккаунта");return new Identity(id,j.path(c.provider==Provider.GOOGLE?"name":"display_name").asText(c.provider.identity));}
 static Request.Builder auth(Provider p,Token t,String endpoint){return new Request.Builder().url(endpoint).header("Authorization",(p==Provider.GOOGLE?"Bearer ":"OAuth ")+t.access);}
 static final class HttpFailure extends IOException{final int status;HttpFailure(int status){super("Сервис вернул HTTP "+status);this.status=status;}}
 static Response response(Request req)throws IOException{Call call=HTTP.newCall(req);DownloadCenter.stream(call::cancel);Response r=call.execute();if(!r.isSuccessful()){int status=r.code();r.close();throw new HttpFailure(status);}return r;}
 static JsonNode json(Request req)throws IOException{try(Response r=response(req)){return bodyJson(r);}}
 private static JsonNode bodyJson(Response r)throws IOException{byte[] b=r.body().byteStream().readNBytes(8*1024*1024+1);if(b.length>8*1024*1024)throw new IOException("Слишком большой ответ сервиса");return b.length==0?JSON.createObjectNode():JSON.readTree(b);}
}
