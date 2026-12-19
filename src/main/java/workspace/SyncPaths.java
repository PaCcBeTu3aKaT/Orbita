package workspace;

import java.io.*;
import java.nio.file.*;
import java.text.Normalizer;
import java.util.*;

/** Portable relative paths with conservative exclusions. */
final class SyncPaths {
    static final int MAX_FILES=10_000;
    private static final Set<String> EXCLUDED=Set.of(".git",".journal",".idea",".gradle",".venv","venv","node_modules","__pycache__","build","target","out","dist","credentials.json","orbita-oauth.properties","oauth-desktop.properties","academy-credentials.json","academy-session.json","secrets.json","local.properties","thumbs.db","desktop.ini");
    static boolean allowed(String name){
        if(name==null||name.isBlank()||name.length()>2048||name.startsWith("/")||name.contains("\\"))return false;
        for(String part:name.split("/",-1)){
            String lower=part.toLowerCase(Locale.ROOT);
            if(part.isBlank()||part.startsWith(".")||part.startsWith("~$")||part.endsWith(" ")||part.endsWith(".")||part.matches(".*[<>:\"|?*\\p{Cntrl}].*")||lower.matches("(con|prn|aux|nul|com[1-9¹²³]|lpt[1-9¹²³])(?:\\..*)?")||EXCLUDED.contains(lower)||lower.startsWith("client_secret")||lower.endsWith(".dpapi")||lower.endsWith(".pem")||lower.endsWith(".p12")||lower.endsWith(".key")||lower.endsWith(".part")||lower.endsWith(".tmp"))return false;
        }return true;
    }
    static String normalized(String name){return Normalizer.normalize(name,Normalizer.Form.NFC);}
    static String portable(String name){return normalized(name).toLowerCase(Locale.ROOT);}
    static void checkCollisions(Collection<String> names)throws IOException{
        Map<String,String> paths=new HashMap<>();Set<String> files=new HashSet<>(),dirs=new HashSet<>();
        for(String name:names){String prefix="";String[] parts=name.split("/");for(int i=0;i<parts.length;i++){
            prefix=prefix.isEmpty()?parts[i]:prefix+"/"+parts[i];String key=portable(prefix);String prior=paths.putIfAbsent(key,prefix);
            if(prior!=null&&!prior.equals(prefix))throw new IOException("Конфликт имён Windows/macOS: "+prior+" / "+prefix);
            boolean file=i==parts.length-1;
            if(file?dirs.contains(key):files.contains(key))throw new IOException("Конфликт файла и папки: "+prefix);
            (file?files:dirs).add(key);
        }}
    }
    static Path resolve(Path root,String name)throws IOException{
        if(!allowed(name))throw new IOException("Непереносимый или служебный путь: "+name);
        Path path=root;for(String part:name.split("/")){path=path.resolve(part);if(Files.isSymbolicLink(path))throw new IOException("Символическая ссылка: "+name);}
        if(!path.normalize().startsWith(root)||path.equals(root))throw new IOException("Путь вне рабочей среды");return path;
    }
    static Map<String,Path> scan(Path root)throws IOException{
        Map<String,Path> result=new TreeMap<>();Set<String> canonical=new HashSet<>();List<String> original=new ArrayList<>();
        Files.walkFileTree(root,new SimpleFileVisitor<>(){
            public FileVisitResult preVisitDirectory(Path p,java.nio.file.attribute.BasicFileAttributes a)throws IOException {
                if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Синхронизация отменена");
                if(Files.exists(p.resolve(".git"),LinkOption.NOFOLLOW_LINKS))return FileVisitResult.SKIP_SUBTREE;
                if(p.equals(root))return FileVisitResult.CONTINUE;
                return allowed(root.relativize(p).toString().replace(File.separatorChar,'/'))?FileVisitResult.CONTINUE:FileVisitResult.SKIP_SUBTREE;
            }
            public FileVisitResult visitFile(Path p,java.nio.file.attribute.BasicFileAttributes a)throws IOException{
                String n=root.relativize(p).toString().replace(File.separatorChar,'/');
                if(a.isRegularFile()&&allowed(n)){if(result.size()>=MAX_FILES)throw new IOException("Лимит синхронизации: "+MAX_FILES+" файлов");if(!canonical.add(portable(n)))throw new IOException("Совпадающие имена файлов для Windows/macOS: "+n);original.add(n);result.put(normalized(n),p);}return FileVisitResult.CONTINUE;
            }
        });checkCollisions(original);return result;
    }
}
