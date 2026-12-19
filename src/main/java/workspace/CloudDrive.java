package workspace;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import okhttp3.*;
import okio.BufferedSink;
import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;

/** Non-overwriting uploads and verified backup downloads. */
final class CloudDrive implements FileProvider {
 private static final String GOOGLE="https://www.googleapis.com/drive/v3/", YANDEX="https://cloud-api.yandex.net/v1/disk";
 private static final MediaType JSON=MediaType.get("application/json; charset=utf-8"), BIN=MediaType.get("application/octet-stream");
 record Remote(String id,String name,long size,String date){@Override public String toString(){return name+"    "+DownloadCenter.format(size)+"    "+date;}}
 record Quota(long used,long total){}
 final CloudOAuth.Config config;private CloudOAuth.Token token;private String root;
 CloudDrive(CloudOAuth.Config config,CloudOAuth.Token token){this.config=config;this.token=token;}
 synchronized CloudOAuth.Token fresh()throws IOException{if(token.expired())token=CloudOAuth.refresh(config,token);return token;}
 CloudOAuth.Identity identity()throws IOException{return CloudOAuth.identity(config,fresh());}
 boolean google(){return config.provider()==CloudOAuth.Provider.GOOGLE;}
 Request.Builder auth(String url)throws IOException{return CloudOAuth.auth(config.provider(),fresh(),url);}
 private JsonNode get(String url)throws IOException{return CloudOAuth.json(auth(url).build());}
 private static String q(String s){return CloudOAuth.enc(s);}
 private static RequestBody json(ObjectNode n){return RequestBody.create(n.toString(),JSON);}
 private static ObjectNode object(){return CloudOAuth.JSON.createObjectNode();}
 Quota quota()throws IOException{JsonNode j=get(google()?GOOGLE+"about?fields=storageQuota":YANDEX);if(google()){j=j.path("storageQuota");return new Quota(j.path("usage").asLong(),j.path("limit").asLong(-1));}return new Quota(j.path("used_space").asLong(),j.path("total_space").asLong(-1));}
 synchronized String root()throws IOException{if(root!=null)return root;if(google()){String query="trashed = false and mimeType = 'application/vnd.google-apps.folder' and appProperties has { key='orbita' and value='root-v1' }";JsonNode files=get(GOOGLE+"files?q="+q(query)+"&fields=files(id)&pageSize=100").path("files");if(!files.isEmpty())root=files.get(0).path("id").asText();else{var n=object();n.put("name","Orbita");n.put("mimeType","application/vnd.google-apps.folder");n.putObject("appProperties").put("orbita","root-v1");root=CloudOAuth.json(auth(GOOGLE+"files?fields=id").post(json(n)).build()).path("id").asText();}if(root.isBlank()){root=null;throw new IOException("Google Диск: папка не создана");}}else{yandexFolder("app:/Orbita");root="app:/Orbita";}return root;}
 private void yandexFolder(String path)throws IOException{String url=YANDEX+"/resources?path="+q(path);Request req=auth(url).put(RequestBody.create(new byte[0],null)).build();try(Response r=CloudOAuth.HTTP.newCall(req).execute()){if(!r.isSuccessful()&&(r.code()!=409||!get(url).path("type").asText().equals("dir")))throw new IOException("Яндекс Диск: папка недоступна ("+r.code()+")");}}
 private String folder(String parent,String name)throws IOException{if(google()){var n=object();n.put("name",name);n.put("mimeType","application/vnd.google-apps.folder");n.putArray("parents").add(parent);String id=CloudOAuth.json(auth(GOOGLE+"files?fields=id").post(json(n)).build()).path("id").asText();if(id.isBlank())throw new IOException("Папка не создана");return id;}String path=join(parent,name);yandexFolder(path);return path;}
 static String uniqueName(String name){int dot=name.lastIndexOf('.');String suffix=dot>0?name.substring(dot):"";String body=dot>0?name.substring(0,dot):name;return body+"-"+UUID.randomUUID()+suffix;}
 static void validateName(String n)throws IOException{if(n.isBlank()||n.equals(".")||n.equals("..")||n.indexOf('/')>=0||n.indexOf('\\')>=0||n.codePoints().anyMatch(Character::isISOControl))throw new IOException("Недопустимое имя для облака");}
 static RequestBody fileBody(Path file,long base,long total)throws IOException{long size=Files.size(file);return new RequestBody(){public MediaType contentType(){return BIN;}public long contentLength(){return size;}public void writeTo(BufferedSink sink)throws IOException{try(InputStream in=Files.newInputStream(file,LinkOption.NOFOLLOW_LINKS)){byte[] buf=new byte[65536];long count=0;for(int n;(n=in.read(buf))!=-1;){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Передача отменена");sink.write(buf,0,n);count+=n;DownloadCenter.report(base+count,total);}if(count!=size)throw new IOException("Файл изменился при передаче");}}};}
 private void uploadFile(Path file,String parent,String name,long base,long total,boolean backup)throws IOException{validateName(name);if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)||!file.toRealPath().equals(file.toAbsolutePath().normalize()))throw new IOException("Недопустимый файл");RequestBody body=fileBody(file,base,total);if(google()){var n=object();n.put("name",name);n.putArray("parents").add(parent);if(backup)n.putObject("appProperties").put("orbitaBackup","1");var multipart=new MultipartBody.Builder().setType(MediaType.get("multipart/related")).addPart(json(n)).addPart(body).build();JsonNode receipt=CloudOAuth.json(auth("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id,size,md5Checksum").post(multipart).build());verifyReceipt(file,receipt,"md5Checksum","MD5");}else{String path=join(parent,name);String href=get(YANDEX+"/resources/upload?overwrite=false&path="+q(path)).path("href").asText();try(Response r=CloudOAuth.response(new Request.Builder().url(transferUrl(href)).put(body).build())){}verifyReceipt(file,get(YANDEX+"/resources?path="+q(path)+"&fields=size,sha256"),"sha256","SHA-256");}}
 static void verifyReceipt(Path file,JsonNode receipt,String field,String algorithm)throws IOException{try{var digest=java.security.MessageDigest.getInstance(algorithm);try(var in=Files.newInputStream(file,LinkOption.NOFOLLOW_LINKS)){byte[] b=new byte[65536];for(int n;(n=in.read(b))!=-1;)digest.update(b,0,n);}String actual=HexFormat.of().formatHex(digest.digest());if(receipt.path("size").asLong(-1)!=Files.size(file)||!actual.equalsIgnoreCase(receipt.path(field).asText("")))throw new IOException("Облачная копия не подтверждена по размеру и контрольной сумме; локальные файлы сохранены");}catch(java.security.NoSuchAlgorithmException e){throw new IOException(e);}}
 static String transferUrl(String url)throws IOException{HttpUrl u=HttpUrl.parse(url);if(u==null||!u.isHttps()||!u.username().isEmpty()||!u.password().isEmpty()||!(u.host().equals("yandex.net")||u.host().endsWith(".yandex.net")||u.host().endsWith(".yandex.ru")||u.host().endsWith(".yandex.com")))throw new IOException("Недопустимый адрес передачи Яндекс Диска");return u.toString();}
 void backup(Path zip)throws IOException{uploadFile(zip,root(),uniqueName("Orbita backup.zip"),0,Files.size(zip),true);}
 void upload(Path source)throws IOException{Path path=source.toAbsolutePath().normalize();if(Files.isSymbolicLink(path)||!path.toRealPath().equals(path))throw new IOException("Ссылки не выгружаются");String name=path.getFileName().toString();validateName(name);if(Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)){uploadFile(path,root(),uniqueName(name),0,Files.size(path),false);return;}if(!Files.isDirectory(path,LinkOption.NOFOLLOW_LINKS))throw new IOException("Нет файла или папки");List<Path> entries=new ArrayList<>();long[] total={0};Files.walkFileTree(path,new SimpleFileVisitor<>(){private void add(Path p)throws IOException{if(entries.size()>=10000)throw new IOException("Лимит 10000 объектов");if(!p.equals(path)){validateName(p.getFileName().toString());entries.add(p);}}public FileVisitResult preVisitDirectory(Path p,BasicFileAttributes a)throws IOException{if(!p.toRealPath().equals(p))throw new IOException("Ссылки не выгружаются");add(p);return FileVisitResult.CONTINUE;}public FileVisitResult visitFile(Path p,BasicFileAttributes a)throws IOException{if(!a.isRegularFile()||!p.toRealPath().equals(p))throw new IOException("Ссылки не выгружаются");add(p);total[0]=Math.addExact(total[0],a.size());return FileVisitResult.CONTINUE;}});Map<Path,String> ids=new HashMap<>();ids.put(path,folder(root(),name+"-"+UUID.randomUUID()));long done=0;for(Path p:entries){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();String parent=ids.get(p.getParent());if(Files.isDirectory(p,LinkOption.NOFOLLOW_LINKS))ids.put(p,folder(parent,p.getFileName().toString()));else{uploadFile(p,parent,p.getFileName().toString(),done,total[0],false);done+=Files.size(p);}}}
 List<Remote> backups()throws IOException{String parent=root();List<Remote> out=new ArrayList<>();if(google()){String token="";for(int i=0;i<10;i++){String query="trashed = false and '"+parent.replace("'","\\'")+"' in parents and appProperties has { key='orbitaBackup' and value='1' }";JsonNode j=get(GOOGLE+"files?q="+q(query)+"&fields=nextPageToken,files(id,name,size,modifiedTime)&pageSize=100"+(token.isBlank()?"":"&pageToken="+q(token)));for(JsonNode f:j.path("files"))out.add(new Remote(f.path("id").asText(),f.path("name").asText(),f.path("size").asLong(),f.path("modifiedTime").asText()));token=j.path("nextPageToken").asText("");if(token.isBlank())break;}}else{for(int offset=0;offset<1000;offset+=100){JsonNode items=get(YANDEX+"/resources?path="+q(parent)+"&limit=100&offset="+offset).path("_embedded").path("items");for(JsonNode f:items)if(f.path("type").asText().equals("file")&&f.path("name").asText().startsWith("Orbita backup-")&&f.path("name").asText().endsWith(".zip"))out.add(new Remote(f.path("path").asText(),f.path("name").asText(),f.path("size").asLong(),f.path("modified").asText()));if(items.size()<100)break;}}return out.stream().sorted(Comparator.comparing(Remote::date).reversed()).toList();}
 void download(Remote remote,Path file)throws IOException{Request req=google()?auth(GOOGLE+"files/"+q(remote.id)+"?alt=media").build():new Request.Builder().url(transferUrl(get(YANDEX+"/resources/download?path="+q(remote.id)).path("href").asText())).build();try(Response r=CloudOAuth.response(req);InputStream in=r.body().byteStream();OutputStream out=Files.newOutputStream(file,StandardOpenOption.CREATE_NEW)){long count=0;byte[] buf=new byte[65536];for(int n;(n=in.read(buf))!=-1;){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();count+=n;if(count>1024L*1024*1024||remote.size>0&&count>remote.size)throw new IOException("Превышен размер копии");out.write(buf,0,n);DownloadCenter.report(count,remote.size);}if(remote.size>0&&count!=remote.size)throw new IOException("Неполная резервная копия");}}
    static final String SYSTEM_NAME="Орбита - системные данные (НЕ УДАЛЯТЬ)";
    static final String WORK_NAME="Орбита - рабочее пространство";
    static final String INSTRUCTIONS="НЕ УДАЛЯЙ ПАПКУ - ПРОЧИТАЙ МЕНЯ.txt";
    static final String README="ВАЖНО! НЕ УДАЛЯЙТЕ ЭТУ ПАПКУ\n\nЭта папка создана Орбитой. Здесь сохраняются профиль, настройки приложения, заметки, календарь и служебные данные. Рабочие документы хранятся отдельно в папке «Орбита - рабочее пространство».\n\nУдаление или изменение служебных данных может привести к потере профиля и возможности его восстановления. Не публикуйте эту папку и не предоставляйте доступ другим людям. Если вы разрешили сохранение авторизации, эти данные также могут дать доступ к связанным сервисам.\n\nПри случайном удалении попробуйте восстановить папку из корзины облачного диска. Не создавайте новую папку поверх прежней. Используйте локальную или независимую резервную копию. Синхронизация Орбиты не должна удалять локальные данные из-за исчезновения облачной папки.\n\nОрбита не использует собственные серверы хранения. Управляйте профилем, резервированием и синхронизацией в настройках приложения.\n";
    private static String literal(String value){return value.replace("\\","\\\\").replace("'","\\'");}
    private static boolean protectedName(String name){return SYSTEM_NAME.equals(name)||WorkSync.FOLDER.equals(name)||name.matches("b-[0-9a-f]{64}|r-[0-9a-f]{64}\\.json")||INSTRUCTIONS.equals(name)||name.startsWith("profile-")&&name.endsWith(".zip")||name.equals("academy-credentials.json")||name.equals(CloudAcademySession.NAME);}
    private static Entry googleEntry(JsonNode j){String name=j.path("name").asText(),mime=j.path("mimeType").asText();return new Entry(j.path("id").asText(),name,mime.equals("application/vnd.google-apps.folder"),j.path("size").asLong(-1),j.path("modifiedTime").asText(),mime,protectedName(name)||j.path("appProperties").path("orbita").asText().equals("system-v2"));}
    private static Entry yandexEntry(JsonNode j){String name=j.path("name").asText(),id=j.path("path").asText();return new Entry(id,name,j.path("type").asText().equals("dir"),j.path("size").asLong(-1),j.path("modified").asText(),j.path("mime_type").asText(),protectedName(name)||id.contains("/"+SYSTEM_NAME+"/"));}
    public String rootId(){return google()?"root":"disk:/";}
    public String label(){return config.provider().disk;}
    public Page list(String parent,String cursor,boolean trash)throws IOException {
        List<Entry> result=new ArrayList<>();String next="";
        if(google()){
            String condition=trash?"trashed = true":"trashed = false and '"+literal(parent)+"' in parents";
            JsonNode j=get(GOOGLE+"files?q="+q(condition)+"&fields=nextPageToken,incompleteSearch,files(id,name,mimeType,size,modifiedTime,appProperties)&pageSize=100"+(cursor==null||cursor.isBlank()?"":"&pageToken="+q(cursor)));
            if(j.path("incompleteSearch").asBoolean())throw new IOException("Поиск на диске не завершён");for(JsonNode f:j.path("files"))result.add(googleEntry(f));next=j.path("nextPageToken").asText("");
        }else{
            int offset=cursor==null||cursor.isBlank()?0:Integer.parseInt(cursor);JsonNode j=get(YANDEX+(trash?"/trash/resources":"/resources")+"?path="+q(trash?"trash:/":parent)+"&limit=100&offset="+offset).path("_embedded");
            for(JsonNode f:j.path("items"))result.add(yandexEntry(f));if(result.size()==100&&offset+100<j.path("total").asLong(Long.MAX_VALUE))next=Integer.toString(offset+100);
        }
        return new Page(result,next);
    }
    List<Entry> children(String parent)throws IOException {
        return collectPages(cursor->list(parent,cursor,false));
    }
    @FunctionalInterface interface PageReader { Page read(String cursor)throws IOException; }
    static List<Entry> collectPages(PageReader reader)throws IOException {
        List<Entry> result=new ArrayList<>();Set<String> cursors=new HashSet<>(),ids=new HashSet<>();String cursor="";
        for(int page=0;page<1000;page++){
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Чтение диска отменено");
            if(!cursors.add(cursor))throw new IOException("Повтор страницы облачного диска");
            Page items=reader.read(cursor);
            for(Entry entry:items.entries()){
                if(entry.id().isBlank()||!ids.add(entry.id()))throw new IOException("Повтор или отсутствие ID облачного объекта");
                result.add(entry);
            }
            cursor=Objects.toString(items.next(),"");if(cursor.isBlank())return result;
        }
        throw new IOException("Слишком много объектов. Используйте постраничный просмотр.");
    }
    static String exactGoogleQuery(String parent,String name){return "trashed = false and '"+literal(parent)+"' in parents and name = '"+literal(name)+"'";}
    Optional<Entry> find(String parent,String name)throws IOException {
        if(google()){
            Entry match=null;String cursor="";
            for(int page=0;page<100;page++){
                JsonNode j=get(GOOGLE+"files?q="+q(exactGoogleQuery(parent,name))+"&fields=nextPageToken,incompleteSearch,files(id,name,mimeType,size,modifiedTime,appProperties)&pageSize=100"+(cursor.isBlank()?"":"&pageToken="+q(cursor)));
                if(j.path("incompleteSearch").asBoolean())throw new IOException("Поиск на диске не завершён");
                for(JsonNode f:j.path("files")){Entry entry=googleEntry(f);if(!entry.name().equals(name))continue;if(match!=null)throw new IOException("Найдено несколько объектов с одним именем: "+name);match=entry;}
                cursor=j.path("nextPageToken").asText("");if(cursor.isBlank())return Optional.ofNullable(match);
            }throw new IOException("Слишком много результатов поиска");
        }
        if(name.isBlank()||name.contains("/")||name.contains("\\")||name.equals(".")||name.equals(".."))return Optional.empty();
        try{Entry e=yandexEntry(get(YANDEX+"/resources?path="+q(join(parent,name))+"&fields=path,name,type,size,modified,mime_type"));return e.name().equals(name)?Optional.of(e):Optional.empty();}
        catch(CloudOAuth.HttpFailure ex){if(ex.status==404)return Optional.empty();throw ex;}
    }
    private void freeName(String parent,String name)throws IOException{validateName(name);if(find(parent,name).isPresent())throw new IOException("Объект с таким именем уже существует");}
    public Entry mkdir(String parent,String name)throws IOException{freeName(parent,name);String id=folder(parent,name);return new Entry(id,name,true,0,"","",protectedName(name));}
    private void mutable(Entry e)throws IOException{if(e.protectedEntry()||protectedName(e.name()))throw new IOException("Системные данные защищены от этой операции");}
    public void rename(Entry e,String name)throws IOException{mutable(e);validateName(name);if(protectedName(name))throw new IOException("Зарезервированное имя");if(google()){var current=get(GOOGLE+"files/"+q(e.id())+"?fields=parents");String parent=current.path("parents").path(0).asText();if(!e.name().equals(name))freeName(parent,name);var data=object();data.put("name",name);CloudOAuth.json(auth(GOOGLE+"files/"+q(e.id())).patch(json(data)).build());}else{int slash=e.id().lastIndexOf('/');String parent=e.id().substring(0,slash+1);move(e,parent,name);}}
    private static String join(String parent,String name){return parent.endsWith("/")?parent+name:parent+"/"+name;}
    public void upload(Path file,String parent,String name)throws IOException{if(protectedName(name))throw new IOException("Зарезервированное имя");uploadSystem(file,parent,name);}
    void uploadSystem(Path file,String parent,String name)throws IOException{freeName(parent,name);uploadFile(file,parent,name,0,Files.size(file),false);}
    private static String exportMime(String mime){return switch(mime){case "application/vnd.google-apps.document"->"application/vnd.openxmlformats-officedocument.wordprocessingml.document";case "application/vnd.google-apps.spreadsheet"->"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";case "application/vnd.google-apps.presentation"->"application/vnd.openxmlformats-officedocument.presentationml.presentation";default->"";};}
    static String exportName(Entry e){return e.name()+switch(e.mime()){case "application/vnd.google-apps.document"->".docx";case "application/vnd.google-apps.spreadsheet"->".xlsx";case "application/vnd.google-apps.presentation"->".pptx";default->"";};}
    public void download(Entry e,Path file)throws IOException{if(e.folder()||e.protectedEntry())throw new IOException("Выберите обычный файл");downloadEntry(e,file);}
    void downloadEntry(Entry e,Path file)throws IOException{
        if(e.folder())throw new IOException("Выберите файл");String export=exportMime(e.mime());
        Request req=google()?auth(GOOGLE+"files/"+q(e.id())+(export.isBlank()?"?alt=media":"/export?mimeType="+q(export))).build():new Request.Builder().url(transferUrl(get(YANDEX+"/resources/download?path="+q(e.id())).path("href").asText())).build();
        Path dest=file.toAbsolutePath().normalize();if(Files.exists(dest,LinkOption.NOFOLLOW_LINKS))throw new FileAlreadyExistsException(dest.toString());Path tmp=Files.createTempFile(dest.getParent(),"orbita-download-",".part");
        try{try(Response r=CloudOAuth.response(req);InputStream in=r.body().byteStream();OutputStream out=Files.newOutputStream(tmp)){long count=0;byte[] buf=new byte[65536];for(int n;(n=in.read(buf))!=-1;){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Передача отменена");count+=n;if(e.size()>=0&&export.isBlank()&&count>e.size())throw new IOException("Размер файла изменился");out.write(buf,0,n);DownloadCenter.report(count,e.size());}if(e.size()>=0&&export.isBlank()&&count!=e.size())throw new IOException("Неполная загрузка");}Files.move(tmp,dest);}finally{Files.deleteIfExists(tmp);}
    }
    public void trash(Entry e)throws IOException{mutable(e);if(google()){var data=object();data.put("trashed",true);CloudOAuth.json(auth(GOOGLE+"files/"+q(e.id())).patch(json(data)).build());}else{try(Response r=CloudOAuth.response(auth(YANDEX+"/resources?path="+q(e.id())+"&permanently=false").delete().build())){if(r.code()==202)throw new IOException("Удаление принято сервисом. Обновите список после завершения операции.");}}}
    public void restore(Entry e)throws IOException{mutable(e);if(google()){var data=object();data.put("trashed",false);CloudOAuth.json(auth(GOOGLE+"files/"+q(e.id())).patch(json(data)).build());}else{try(Response r=CloudOAuth.response(auth(YANDEX+"/trash/resources/restore?path="+q(e.id())+"&overwrite=false").put(RequestBody.create(new byte[0],null)).build())){if(r.code()==202)throw new IOException("Восстановление принято сервисом. Обновите список после завершения.");}}}
    public void copy(Entry e,String parent,String name)throws IOException{mutable(e);freeName(parent,name);if(google()){if(e.folder())throw new IOException("Копирование папки Google требует поэлементной операции");var data=object();data.put("name",name);data.putArray("parents").add(parent);CloudOAuth.json(auth(GOOGLE+"files/"+q(e.id())+"/copy").post(json(data)).build());}else{try(Response r=CloudOAuth.response(auth(YANDEX+"/resources/copy?from="+q(e.id())+"&path="+q(join(parent,name))+"&overwrite=false").post(RequestBody.create(new byte[0],null)).build())){if(r.code()==202)throw new IOException("Копирование принято сервисом. Обновите список после завершения.");}}}
    public void move(Entry e,String parent,String name)throws IOException{mutable(e);freeName(parent,name);if(google()){var current=get(GOOGLE+"files/"+q(e.id())+"?fields=parents");var parents=new ArrayList<String>();current.path("parents").forEach(j->parents.add(j.asText()));var data=object();data.put("name",name);CloudOAuth.json(auth(GOOGLE+"files/"+q(e.id())+"?addParents="+q(parent)+"&removeParents="+q(String.join(",",parents))).patch(json(data)).build());}else{try(Response r=CloudOAuth.response(auth(YANDEX+"/resources/move?from="+q(e.id())+"&path="+q(join(parent,name))+"&overwrite=false").post(RequestBody.create(new byte[0],null)).build())){if(r.code()==202)throw new IOException("Перемещение принято сервисом. Обновите список после завершения.");}}}
    record WorkspaceFolders(String system,String work){}
    synchronized WorkspaceFolders workspaceFolders(boolean create)throws IOException{
        String system=managedFolder(SYSTEM_NAME,"system-v2",create),work=managedFolder(WORK_NAME,"work-v2",create);
        if(system.isBlank()||work.isBlank())throw new IOException("Облачные папки Орбиты отсутствуют. Локальные данные сохранены.");
        return new WorkspaceFolders(system,work);
    }
    synchronized Optional<WorkspaceFolders> existingWorkspaceFolders()throws IOException{
        String system=managedFolder(SYSTEM_NAME,"system-v2",false),work=managedFolder(WORK_NAME,"work-v2",false);
        if(system.isBlank()&&work.isBlank())return Optional.empty();
        if(system.isBlank()||work.isBlank())throw new IOException("Одна из облачных папок Орбиты отсутствует. Проверьте корзину.");
        return Optional.of(new WorkspaceFolders(system,work));
    }
    private String managedFolder(String name,String role,boolean create)throws IOException{
        if(google()){
            var entries=get(GOOGLE+"files?q="+q("trashed = false and mimeType = 'application/vnd.google-apps.folder' and appProperties has { key='orbita' and value='"+role+"' }")+"&fields=files(id,name)&pageSize=100").path("files");
            if(entries.size()>1)throw new IOException("Несколько системных папок Орбиты");if(entries.size()==1)return entries.get(0).path("id").asText();if(!create)return "";
            if(find(rootId(),name).isPresent())throw new IOException("Папка с таким именем уже существует. Проверьте её содержимое.");var data=object();data.put("name",name);data.put("mimeType","application/vnd.google-apps.folder");data.putObject("appProperties").put("orbita",role);return CloudOAuth.json(auth(GOOGLE+"files?fields=id").post(json(data)).build()).path("id").asText();
        }
        var entry=find(rootId(),name);if(entry.isPresent()){if(!entry.get().folder())throw new IOException("Имя папки занято");return entry.get().id();}return create?mkdir(rootId(),name).id():"";
    }
    /** Refuse known shared folders; never make a public link or use a local plaintext temporary file. */
    private void privateObject(String id)throws IOException{
        if(google()){
            JsonNode permissions=get(GOOGLE+"files/"+q(id)+"/permissions?fields=nextPageToken,permissions(type,role)&pageSize=100");
            if(permissions.path("nextPageToken").isTextual()||!permissions.path("permissions").isArray()||permissions.path("permissions").isEmpty())throw new IOException("Не удалось подтвердить приватность папки");
            for(JsonNode p:permissions.path("permissions"))if(!p.path("role").asText().equals("owner")||!p.path("type").asText().equals("user"))throw new IOException("Системная папка имеет общий доступ. Облачная авторизация запрещена.");
        }else{
            JsonNode node=get(YANDEX+"/resources?path="+q(id)+"&fields=public_url,public_key,share");
            if(!node.path("public_url").asText("").isBlank()||!node.path("public_key").asText("").isBlank()||node.path("share").isObject()&&!node.path("share").isEmpty())throw new IOException("Системная папка имеет общий доступ. Облачная авторизация запрещена.");
        }
    }
    void requirePrivateSyncFolder(String id)throws IOException{privateObject(id);}
    byte[] readAcademySecret(String system)throws IOException{return readAcademySecret(system,CloudAcademyCredentials.NAME);}
    byte[] readAcademySecret(String system,String name)throws IOException{
        privateObject(system);var entry=find(system,name);if(entry.isEmpty())return null;Entry e=entry.get();if(e.folder()||e.size()>65536)throw new IOException("Недоступны данные облачной авторизации");privateObject(e.id());
        Request req=google()?auth(GOOGLE+"files/"+q(e.id())+"?alt=media").build():new Request.Builder().url(transferUrl(get(YANDEX+"/resources/download?path="+q(e.id())).path("href").asText())).build();
        try(Response r=CloudOAuth.response(req)){byte[] bytes=r.body().byteStream().readNBytes(65537);if(bytes.length>65536)throw new IOException("Недоступны данные облачной авторизации");return bytes;}
    }
    void writeAcademySecret(String system,byte[] bytes)throws IOException{writeAcademySecret(system,bytes,true);}
    synchronized void writeAcademySecret(String system,byte[] bytes,boolean replace)throws IOException{writeAcademySecret(system,CloudAcademyCredentials.NAME,bytes,replace);}
    synchronized void writeAcademySecret(String system,String name,byte[] bytes,boolean replace)throws IOException{
        if(bytes.length>65536)throw new IOException("Слишком большой файл авторизации");privateObject(system);var prior=find(system,name);if(!replace&&prior.isPresent())throw new java.nio.file.FileAlreadyExistsException(name);if(prior.isPresent()){if(prior.get().folder())throw new IOException("Имя файла авторизации занято");privateObject(prior.get().id());}
        RequestBody body=RequestBody.create(bytes,BIN);
        if(google()){
            if(prior.isPresent())CloudOAuth.json(auth("https://www.googleapis.com/upload/drive/v3/files/"+q(prior.get().id())+"?uploadType=media").patch(body).build());
            else{var n=object();n.put("name",name);n.putArray("parents").add(system);n.putObject("appProperties").put("orbita","system-v2");var multipart=new MultipartBody.Builder().setType(MediaType.get("multipart/related")).addPart(json(n)).addPart(body).build();CloudOAuth.json(auth("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart").post(multipart).build());}
        }else{String href=get(YANDEX+"/resources/upload?overwrite="+prior.isPresent()+"&path="+q(join(system,name))).path("href").asText();try(Response r=CloudOAuth.response(new Request.Builder().url(transferUrl(href)).put(body).build())){}}
        byte[] check=readAcademySecret(system,name);try{if(check==null||!java.security.MessageDigest.isEqual(bytes,check))throw new IOException("Облачная запись авторизации не подтверждена");}finally{if(check!=null)Arrays.fill(check,(byte)0);}
    }
    synchronized void deleteAcademySecret(String system)throws IOException{deleteAcademySecret(system,CloudAcademyCredentials.NAME);}
    synchronized void deleteAcademySecret(String system,String name)throws IOException{
        privateObject(system);var prior=find(system,name);if(prior.isEmpty())return;Entry e=prior.get();if(e.folder())throw new IOException("Имя файла авторизации занято папкой");privateObject(e.id());
        String url=google()?GOOGLE+"files/"+q(e.id()):YANDEX+"/resources?path="+q(e.id())+"&permanently=true";
        try(Response r=CloudOAuth.response(auth(url).delete().build())){}
        if(find(system,name).isPresent())throw new IOException("Удаление ещё не подтверждено сервисом. Проверьте диск и повторите команду.");
    }
    void ensureInstructions(String system)throws IOException{if(find(system,INSTRUCTIONS).isPresent())return;Path tmp=Files.createTempFile("orbita-readme-",".txt");try{Files.writeString(tmp,README);uploadFile(tmp,system,INSTRUCTIONS,0,Files.size(tmp),false);}finally{Files.deleteIfExists(tmp);}}

}
