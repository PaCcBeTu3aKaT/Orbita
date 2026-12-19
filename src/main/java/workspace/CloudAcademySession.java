package workspace;

import java.io.IOException;
import java.nio.file.*;
import java.util.Arrays;
import ru.javajournal.core.api.TopAcademySource;

/**
 * Portable session, protected by the authenticated primary cloud account and
 * the provider's private storage ACL, explicitly approved by the profile owner.
 * The account controlling the disk can read the credentials. This is not an
 * independently encrypted vault. Never export, log or sync the entry as a work file.
 */
final class CloudAcademySession {
    static final String NAME="academy-session.json";
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    record Saved(int version,String profile,String provider,String account,String binding,String token,String username,String password) {
        boolean renewable(){return version==2&&username!=null&&password!=null;}

        @Override public String toString(){return "Cloud Academy session [redacted]";}
    }
    interface Storage {
        byte[] read() throws IOException;
        void write(byte[] data) throws IOException;
        void delete() throws IOException;
    }
    static Storage cloud(CloudDrive drive,String system){
        return new Storage(){
            public byte[] read()throws IOException{return drive.readAcademySecret(system,NAME);}
            public void write(byte[] data)throws IOException{drive.writeAcademySecret(system,NAME,data,true);}
            public void delete()throws IOException{drive.deleteAcademySecret(system,NAME);}
        };
    }
    static void validate(Saved s,OrbitaProfile p,Path root)throws IOException{
        if(s==null||(s.version()!=1&&s.version()!=2)||!p.id().equals(s.profile())||p.primaryId().isBlank()||
            !p.primaryProvider().equals(s.provider())||!p.primaryId().equals(s.account())||
            s.binding()==null||!s.binding().matches("[a-f0-9]{64}")||s.token()==null||s.token().isBlank()||
            s.token().length()>16000)throw new IOException("Облачная сессия не соответствует профилю");
        if(s.version()==2&&(s.username()==null||s.username().isBlank()||s.username().length()>512||
            s.password()==null||s.password().isBlank()||s.password().length()>4096||
            !Disk.key(s.username().strip()).equals(s.binding())))throw new IOException("Некорректные данные входа в Академию");
        if(s.version()==1&&(s.username()!=null||s.password()!=null))throw new IOException("Некорректная версия облачной сессии");
        Path binding=root.resolve(".journal/academy-account");
        if(Files.exists(binding,LinkOption.NOFOLLOW_LINKS)&&(!Files.isRegularFile(binding,LinkOption.NOFOLLOW_LINKS)||
            Files.size(binding)>128||!Files.readString(binding).equals(s.binding())))throw new IOException("Облачная сессия относится к другому журналу");
    }
    static Saved read(Storage storage,OrbitaProfile profile,Path root)throws IOException{
        byte[] data=storage.read();if(data==null)return null;
        try{
            if(data.length==0||data.length>65536)throw new IOException("Недоступна облачная сессия");
            Saved saved;
            try{saved=CloudOAuth.JSON.readValue(data,Saved.class);}catch(Exception e){throw new IOException("Некорректная облачная сессия");}
            validate(saved,profile,root);return saved;
        }finally{Arrays.fill(data,(byte)0);}
    }
    static void save(Storage storage,OrbitaProfile profile,Path root,String token)throws IOException{
        save(storage,profile,root,token,null,null);
    }
    static void save(Storage storage,OrbitaProfile profile,Path root,String token,String username,String password)throws IOException{
        Path file=root.resolve(".journal/academy-account");
        if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)||Files.size(file)>128)throw new IOException("Журнал не привязан");
        String binding=Files.readString(file);
        Saved existing=read(storage,profile,root);
        if(existing!=null&&!existing.binding().equals(binding))throw new IOException("На диске сохранён другой журнал");
        if(username==null&&password==null&&existing!=null&&existing.renewable()){
            username=existing.username();password=existing.password();
        }
        var saved=new Saved(username==null&&password==null?1:2,profile.id(),profile.primaryProvider(),profile.primaryId(),binding,token,username,password);
        validate(saved,profile,root);
        if(saved.equals(existing))return;
        byte[] bytes=CloudOAuth.JSON.writeValueAsBytes(saved);
        try{storage.write(bytes);}finally{Arrays.fill(bytes,(byte)0);}
    }
    @FunctionalInterface interface SessionLoader<T>{T load(String token)throws Exception;}
    @FunctionalInterface interface PasswordLoader<T>{T load(String username,String password)throws Exception;}
    static <T> T resolve(Saved saved,SessionLoader<T> loader,PasswordLoader<T> login)throws Exception{
        T result;
        try{result=loader.load(saved.token());}
        catch(TopAcademySource.AuthException expired){
            if(!saved.renewable()||login==null)throw expired;
            result=login.load(saved.username(),saved.password());
        }
        if(result==null)throw new IOException("Сессия не подтверждена Академией");
        return result;
    }
    private static void bind(Path root,Saved saved)throws IOException{
        Path file=root.resolve(".journal/academy-account");
        if(!Files.exists(file,LinkOption.NOFOLLOW_LINKS))Files.writeString(file,saved.binding(),StandardOpenOption.CREATE_NEW);
    }
    static <T> T restoreWith(Storage storage,OrbitaProfile profile,Path root,boolean temporary,SessionLoader<T> loader)throws Exception{
        var saved=read(storage,profile,root);if(saved==null)return null;
        T source=resolve(saved,loader,null);bind(root,saved);
        if(!temporary)try{AcademySessionStore.save(root,saved.token(),false);}catch(Exception ignored){}
        return source;
    }
    static TopAcademySource restore(Storage storage,OrbitaProfile profile,Path root,boolean temporary)throws Exception{
        var saved=read(storage,profile,root);if(saved==null)return null;
        var source=resolve(saved,TopAcademySource::restoreSession,TopAcademySource::login);
        bind(root,saved);
        String username=saved.renewable()?saved.username():"", password=saved.renewable()?saved.password():"";
        try{AcademySessionStore.attach(root,source,username,password,!temporary,temporary);}catch(Exception ignored){}
        // An expired stored token was replaced by a successful password login.
        // Refresh only an existing record; never resurrect a revoked cloud login.
        if(!source.sessionToken().equals(saved.token()))try{refresh(storage,profile,root,source.sessionToken());}catch(IOException ignored){}
        return source;
    }
    static void refresh(Storage storage,OrbitaProfile profile,Path root,String token)throws IOException{
        if(read(storage,profile,root)!=null)save(storage,profile,root,token);
    }
}
