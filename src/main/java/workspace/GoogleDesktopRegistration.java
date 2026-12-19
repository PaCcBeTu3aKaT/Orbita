package workspace;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Arrays;
import java.util.Properties;

/** Only the desktop application's registration. Never accepts account tokens or profile data. */
final class GoogleDesktopRegistration {
    private static final String ID="ORBITA_GOOGLE_CLIENT_ID", SECRET="ORBITA_GOOGLE_CLIENT_SECRET";
    private static final int LIMIT=16384;
    interface Protection { byte[] apply(byte[] data,boolean encrypt) throws IOException; }

    private GoogleDesktopRegistration(){}
    private static Path file(){
        return Path.of(System.getProperty("user.home"),".orbita","google-desktop.dpapi");
    }

    static void rememberPackaged(){
        if(!WindowsDpapi.supported())return;
        var resource=CloudOAuth.class.getResource("oauth-desktop.properties");
        if(resource==null||!"jar".equals(resource.getProtocol()))return;
        try{remember(file(),CloudOAuth.Config.packagedClients(),WindowsDpapi::crypt);}
        catch(IOException|RuntimeException ignored){/* A read-only home must not block a packaged login. */}
    }

    static String lookup(String id){
        if(!WindowsDpapi.supported()||Boolean.getBoolean("orbita.verifyPackage"))return "";
        return lookup(file(),id,WindowsDpapi::crypt);
    }

    static String lookup(Path path,String id,Protection protection){
        if(id.isBlank()||!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS))return "";
        byte[] clear=null;
        try(var in=Files.newInputStream(path,LinkOption.NOFOLLOW_LINKS)){
            byte[] data=in.readNBytes(LIMIT+1);
            if(data.length==0||data.length>LIMIT)return "";
            clear=protection.apply(data,false);
            String value=new String(clear,StandardCharsets.UTF_8);
            if(!value.startsWith(id+"\n"))return "";
            String secret=value.substring(id.length()+1);
            return secret.matches("[A-Za-z0-9._~+/=:-]{1,512}")?secret:"";
        }catch(IOException|RuntimeException ignored){return "";}
        finally{if(clear!=null)Arrays.fill(clear,(byte)0);}
    }

    static void remember(Path path,Properties packaged,Protection protection)throws IOException{
        String id=packaged.getProperty(ID,"").strip(),secret=packaged.getProperty(SECRET,"").strip();
        if(id.isEmpty()||secret.isEmpty()||secret.equals(lookup(path,id,protection)))return;
        byte[] clear=(id+"\n"+secret).getBytes(StandardCharsets.UTF_8);
        byte[] encrypted;
        try{encrypted=protection.apply(clear,true);}finally{Arrays.fill(clear,(byte)0);}
        Files.createDirectories(path.getParent());
        Path tmp=Files.createTempFile(path.getParent(),"registration-",".part");
        try{
            Files.write(tmp,encrypted);
            try{Files.move(tmp,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException e){Files.move(tmp,path,StandardCopyOption.REPLACE_EXISTING);}
        }finally{Files.deleteIfExists(tmp);}
    }
}
