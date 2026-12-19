package workspace;

import java.io.IOException;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import ru.javajournal.core.api.TopAcademySource;

/** Local, opt-in credentials; DPAPI CurrentUser. Reads legacy token-only files. */
final class AcademySessionStore {
    record Credentials(String username,String password,String token) {
        @Override public String toString(){return "Academy credentials [redacted]";}
    }
    // Current-process credentials, only while the live journal source exists.
    private static final java.util.Map<TopAcademySource,Credentials> ACTIVE=java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());
    static Credentials active(TopAcademySource source){return ACTIVE.get(source);}
    static void forget(TopAcademySource source){if(source!=null)ACTIVE.remove(source);}
    static Path file(Path root){return root.resolve(".journal/academy-session.dpapi");}
    static boolean available(Path root){return GitHubSessionStore.supported()&&Files.isRegularFile(file(root),LinkOption.NOFOLLOW_LINKS);}
    static void save(Path root,String token,boolean temporary)throws Exception{save(root,new Credentials("","",token),temporary);}
    static void save(Path root,Credentials value,boolean temporary)throws Exception{
        if(temporary||!GitHubSessionStore.supported())return;
        String cipher=GitHubSessionStore.crypt(Base64.getEncoder().encodeToString(CloudOAuth.JSON.writeValueAsBytes(value)),true);
        Path target=file(root),temp=Files.createTempFile(target.getParent(),"academy-session-",".part");
        try{Files.writeString(temp,cipher);try{Files.move(temp,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}catch(AtomicMoveNotSupportedException ex){Files.move(temp,target,StandardCopyOption.REPLACE_EXISTING);}}finally{Files.deleteIfExists(temp);}
    }
    static Credentials credentials(Path root)throws Exception{
        if(!available(root))return null;
        if(Files.size(file(root))>65536)throw new IOException("Недоступна сохранённая сессия");
        String value=new String(Base64.getDecoder().decode(GitHubSessionStore.crypt(Files.readString(file(root)),false)),StandardCharsets.UTF_8);
        return value.startsWith("{")?CloudOAuth.JSON.readValue(value,Credentials.class):new Credentials("","",value);
    }
    static String load(Path root)throws Exception{var value=credentials(root);return value==null?null:value.token();}
    static TopAcademySource restore(Path root)throws Exception{
        var saved=credentials(root);if(saved==null)throw new TopAcademySource.AuthException("Сохранённая сессия отсутствует");
        TopAcademySource source;
        try{source=TopAcademySource.restoreSession(saved.token());}
        catch(TopAcademySource.AuthException expired){if(saved.username().isBlank()||saved.password().isBlank())throw expired;source=TopAcademySource.login(saved.username(),saved.password());}
        try{attach(root,source,saved.username(),saved.password(),true,false);}catch(Exception ex){java.util.logging.Logger.getLogger(AcademySessionStore.class.getName()).warning("Сессия восстановлена, но обновить защищённое хранилище не удалось");}return source;
    }
    static void attach(Path root,TopAcademySource source,String username,String password,boolean persist,boolean temporary)throws Exception{
        if(!username.isBlank()&&!password.isBlank()){
            ACTIVE.put(source,new Credentials(username,password,source.sessionToken()));
            source.enableReauthentication(()->{
            var renewed=TopAcademySource.login(username,password);
            if(persist)try{save(root,new Credentials(username,password,renewed.sessionToken()),temporary);}catch(Exception ex){java.util.logging.Logger.getLogger(AcademySessionStore.class.getName()).warning("Не удалось сохранить обновлённую сессию Академии");}
            return renewed.sessionToken();
        });}
        if(persist)save(root,new Credentials(username,password,source.sessionToken()),temporary);
    }
    static void clear(Path root)throws IOException{Files.deleteIfExists(file(root));}
}
