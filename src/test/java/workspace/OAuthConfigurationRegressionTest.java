package workspace;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.io.IOException;
import static org.junit.jupiter.api.Assertions.*;

class OAuthConfigurationRegressionTest {
    @TempDir Path temp;
    @Test void yandexPkceSignInDoesNotDependOnRotatedSecret(){
        var code=java.util.Map.of("grant_type","authorization_code","code","fixture-code","code_verifier","fixture-verifier");
        var yandex=new CloudOAuth.Config(CloudOAuth.Provider.YANDEX,CloudOAuth.Purpose.DRIVE,"fixture-yandex","obsolete-secret",53682);
        var google=new CloudOAuth.Config(CloudOAuth.Provider.GOOGLE,CloudOAuth.Purpose.DRIVE,"fixture-google","google-secret",0);
        for(var cfg:java.util.List.of(yandex,new CloudOAuth.Config(CloudOAuth.Provider.YANDEX,CloudOAuth.Purpose.IDENTITY,"fixture-yandex","",53682))){
            var yandexForm=CloudOAuth.tokenForm(cfg,code);
            assertTrue(java.util.stream.IntStream.range(0,yandexForm.size()).noneMatch(i->yandexForm.name(i).equals("client_secret")));
            assertTrue(java.util.stream.IntStream.range(0,yandexForm.size()).anyMatch(i->yandexForm.name(i).equals("code_verifier")));
        }
        var googleForm=CloudOAuth.tokenForm(google,code);
        assertTrue(java.util.stream.IntStream.range(0,googleForm.size()).anyMatch(i->googleForm.name(i).equals("client_secret")));
        var refresh=CloudOAuth.tokenForm(yandex,java.util.Map.of("grant_type","refresh_token","refresh_token","fixture-refresh"));
        assertTrue(java.util.stream.IntStream.range(0,refresh.size()).anyMatch(i->refresh.name(i).equals("client_secret")));
    }
    @Test void registrationIsScopedToTheInstalledClientAndDoesNotSaveAccountData()throws Exception{
        var path=temp.resolve("desktop.dpapi");
        var props=new java.util.Properties();
        props.setProperty("ORBITA_GOOGLE_CLIENT_ID","fixture");
        props.setProperty("ORBITA_GOOGLE_CLIENT_SECRET","fixture-secret");
        props.setProperty("access_token","must-not-be-saved");
        GoogleDesktopRegistration.Protection fixture=(data,encrypt)->{
            if(encrypt)assertEquals("fixture\nfixture-secret",new String(data,java.nio.charset.StandardCharsets.UTF_8));
            return data.clone();
        };
        GoogleDesktopRegistration.remember(path,props,fixture);
        assertEquals("fixture-secret",GoogleDesktopRegistration.lookup(path,"fixture",fixture));
        assertEquals("",GoogleDesktopRegistration.lookup(path,"other",fixture));
        assertEquals("",GoogleDesktopRegistration.lookup(path,"fixture",(data,encrypt)->{throw new IOException();}));
        Files.writeString(path,"broken");
        assertEquals("",GoogleDesktopRegistration.lookup(path,"fixture",fixture));
        GoogleDesktopRegistration.remember(path,props,fixture);
        assertEquals("fixture-secret",GoogleDesktopRegistration.lookup(path,"fixture",fixture));
    }
    @Test void missingGoogleClientIdStopsBeforeBrowserAndTokenExchange(){
        for(var purpose:CloudOAuth.Purpose.values()){
            var config=new CloudOAuth.Config(CloudOAuth.Provider.GOOGLE,purpose,"","",0);
            assertFalse(config.configured());
            var opened=new AtomicBoolean();
            var error=assertThrows(IOException.class,()->CloudOAuth.authorize(config,url->opened.set(true)));
            assertFalse(opened.get());
            assertFalse(error.getMessage().contains("properties"));
        }
    }
    @Test void googlePublicDesktopUsesPkceWithoutSendingAnEmptySecret()throws Exception{
        for(var purpose:CloudOAuth.Purpose.values()){
            var config=new CloudOAuth.Config(CloudOAuth.Provider.GOOGLE,purpose,"test-id","",0);
            assertTrue(config.configured());
            var opened=new AtomicBoolean();
            assertThrows(java.util.concurrent.CancellationException.class,()->CloudOAuth.authorize(config,url->{
                var uri=java.net.URI.create(url);
                assertEquals("accounts.google.com",uri.getHost());
                assertTrue(uri.getRawQuery().contains("code_challenge_method=S256"));
                assertFalse(url.contains("client_secret"));
                opened.set(true);
                throw new java.util.concurrent.CancellationException();
            }));
            assertTrue(opened.get());
            var code=java.util.Map.of("grant_type","authorization_code","code_verifier","fixture-verifier","code","fixture");
            var refresh=java.util.Map.of("grant_type","refresh_token","refresh_token","fixture");
            for(var values:java.util.List.of(code,refresh)){
                var form=CloudOAuth.tokenForm(config,values);
                var fields=new java.util.HashMap<String,String>();
                for(int i=0;i<form.size();i++)fields.put(form.name(i),form.value(i));
                assertEquals("test-id",fields.remove("client_id"));
                assertEquals(values,fields);
            }
        }
    }
    @Test void privateConfigUsesFullPairForIdentityAndDrive()throws Exception{
        Path config=temp.resolve("orbita-oauth.properties");
        Files.writeString(config,"ORBITA_GOOGLE_CLIENT_ID=fixture-google\nORBITA_GOOGLE_CLIENT_SECRET=fixture-secret\n");
        String previous=System.getProperty("ORBITA_OAUTH_CONFIG");
        try{
            System.setProperty("ORBITA_OAUTH_CONFIG",config.toString());
            for(var purpose:CloudOAuth.Purpose.values()){
                var loaded=CloudOAuth.Config.load(CloudOAuth.Provider.GOOGLE,purpose);
                assertTrue(loaded.configured());
                assertEquals("fixture-google",loaded.clientId());
                assertEquals("fixture-secret",loaded.clientSecret());
            }
        }finally{if(previous==null)System.clearProperty("ORBITA_OAUTH_CONFIG");else System.setProperty("ORBITA_OAUTH_CONFIG",previous);}
    }
    @Test void idOnlyOverrideCompletesFromMatchingLocalRegistration()throws Exception{
        Path config=temp.resolve("orbita-oauth.properties");
        Files.writeString(config,"ORBITA_GOOGLE_CLIENT_ID=fixture-google\nORBITA_GOOGLE_CLIENT_SECRET=fixture-secret\n");
        String priorConfig=System.getProperty("ORBITA_OAUTH_CONFIG"),priorId=System.getProperty("ORBITA_GOOGLE_CLIENT_ID");
        try{
            System.setProperty("ORBITA_OAUTH_CONFIG",config.toString());
            System.setProperty("ORBITA_GOOGLE_CLIENT_ID","fixture-google");
            assertEquals("fixture-secret",CloudOAuth.Config.load(CloudOAuth.Provider.GOOGLE,CloudOAuth.Purpose.DRIVE).clientSecret());
            System.setProperty("ORBITA_GOOGLE_CLIENT_ID","different-google");
            assertTrue(CloudOAuth.Config.load(CloudOAuth.Provider.GOOGLE,CloudOAuth.Purpose.DRIVE).clientSecret().isEmpty());
        }finally{
            if(priorConfig==null)System.clearProperty("ORBITA_OAUTH_CONFIG");else System.setProperty("ORBITA_OAUTH_CONFIG",priorConfig);
            if(priorId==null)System.clearProperty("ORBITA_GOOGLE_CLIENT_ID");else System.setProperty("ORBITA_GOOGLE_CLIENT_ID",priorId);
        }
    }
    @Test void guestIdentityBindingNeverWritesPersistentProviderAssociation()throws Exception{
        Path base=temp.resolve("profiles");
        Path root=Files.createDirectories(base.resolve("Temporary/session-fixture"));
        WorkspaceStore ws=new WorkspaceStore(root);
        OrbitaProfile initial=OrbitaProfile.open(ws.root);
        OrbitaProfile bound=CloudProfiles.attachIdentity(base,root,initial,CloudOAuth.Provider.GOOGLE,
            new CloudOAuth.Identity("guest-user","Guest"),true);
        assertEquals("guest-user",bound.primaryId());
        assertTrue(bound.accounts().containsKey("GOOGLE:guest-user"));
        assertTrue(OrbitaProfile.open(root).accounts().isEmpty());
        assertFalse(Files.exists(base.resolve(".accounts")));
        assertFalse(Files.exists(CloudProfiles.tokenFile(root,CloudOAuth.Provider.GOOGLE)));
    }
    @Test void tokenErrorsReadFixedDiagnosticWithoutExposingProviderPayload(){
        var invalid=CloudOAuth.tokenFailure(CloudOAuth.Provider.GOOGLE,400,"invalid_client").getMessage();
        assertTrue(invalid.contains("HTTP 400"));assertTrue(invalid.contains("регистрация приложения"));
        assertTrue(CloudOAuth.tokenFailure(CloudOAuth.Provider.GOOGLE,400,"invalid_grant").getMessage().contains("Повторите вход"));
        assertFalse(CloudOAuth.tokenFailure(CloudOAuth.Provider.GOOGLE,400,"secret-access-token").getMessage().contains("secret-access-token"));
    }
}
