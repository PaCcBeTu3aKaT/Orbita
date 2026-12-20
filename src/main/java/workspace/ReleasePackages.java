package workspace;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.security.spec.X509EncodedKeySpec;
import java.util.*;
import java.util.zip.*;

/** Signed, immutable package slots. No code is executed and no running application is replaced here. */
final class ReleasePackages {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final long LIMIT = 512L * 1024 * 1024, EXPANDED = 2L * 1024 * 1024 * 1024;
    private static final int MAX_ENTRIES = 20000;
    record Manifest(String id, String kind, String version, String channel, String platform,
                    String minOrbita, String maxOrbita, String sha256, List<String> permissions,
                    List<String> dependencies, String description, String entrypoint) {}
    record Slot(Manifest manifest, String signer, Path path, long size) {
        @Override public String toString(){return manifest.id()+" — "+manifest.version()+" ("+("plugin".equals(manifest.kind())?"Приложение":"Пакет обновления")+", "+DownloadCenter.format(size)+")";}
    }
    private static final Object STORE_LOCK=new Object();
    private final Path root;
    ReleasePackages(Path root) throws IOException {
        this.root=root.toAbsolutePath().normalize();
        for(Path cursor=this.root;cursor!=null;cursor=cursor.getParent())
            if(Files.exists(cursor,LinkOption.NOFOLLOW_LINKS)&&!Files.isDirectory(cursor,LinkOption.NOFOLLOW_LINKS))throw new IOException("Недоступный каталог пакетов");
        Files.createDirectories(this.root);
        checkRoot();
    }
    private void checkRoot() throws IOException {
        for(Path cursor=root;cursor!=null;cursor=cursor.getParent())
            if(!Files.isDirectory(cursor,LinkOption.NOFOLLOW_LINKS))throw new IOException("Недоступный каталог пакетов");
    }
    static String platform(){
        String os=System.getProperty("os.name").toLowerCase(Locale.ROOT);
        String arch=System.getProperty("os.arch").toLowerCase(Locale.ROOT);
        return (os.contains("win")?"windows":os.contains("mac")?"macos":os.contains("linux")?"linux":"unknown")
            +"-"+(Set.of("amd64","x86_64").contains(arch)?"x64":Set.of("arm64","aarch64").contains(arch)?"arm64":"unknown");
    }
    static int compareVersion(String a,String b) {
        int[] aa=version(a),bb=version(b);
        for(int i=0;i<3;i++){int c=Integer.compare(aa[i],bb[i]);if(c!=0)return c;}return 0;
    }
    // Only the running application may have the development suffix. Published packages remain X.Y.Z.
    private static String numericBuild(String current){
        return current.endsWith("-dev")?current.substring(0,current.length()-4):current;
    }
    static boolean newer(String candidate,String current){
        int comparison=compareVersion(candidate,numericBuild(current));
        return comparison>0||(comparison==0&&current.endsWith("-dev"));
    }
    private static int[] version(String s){
        if(s==null||!s.matches("(0|[1-9][0-9]{0,5})\\.(0|[1-9][0-9]{0,5})\\.(0|[1-9][0-9]{0,5})"))throw new IllegalArgumentException("Версия должна иметь формат X.Y.Z");
        return Arrays.stream(s.split("\\.")).mapToInt(Integer::parseInt).toArray();
    }
    private static String hash(byte[] b)throws GeneralSecurityException{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}
    static PublicKey publicKey(Path file)throws IOException,GeneralSecurityException{
        if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)||Files.size(file)>4096)throw new IOException("Недопустимый ключ");
        return KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(boundedFile(file,4096)));
    }
    static String fingerprint(PublicKey key)throws GeneralSecurityException{return hash(key.getEncoded());}
    private static void validate(Manifest m,String current,String channel) throws IOException {
        try {
            if(m.id()==null||!m.id().matches("[a-z][a-z0-9-]{0,62}")||m.id().matches("(?i)(CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])")||!Set.of("plugin","update").contains(m.kind())
                ||!Set.of("stable","preview").contains(m.channel())||!m.channel().equals(channel)
                ||!(platform().equals(m.platform())||("plugin".equals(m.kind())&&"any".equals(m.platform())))
                ||m.sha256()==null||!m.sha256().matches("[0-9a-f]{64}")
                ||m.permissions()==null||m.dependencies()==null||!m.dependencies().isEmpty()
                ||m.permissions().size()>32||m.permissions().stream().anyMatch(x->x==null||x.isBlank()||x.length()>200)
                ||m.description()==null||m.description().length()>4000
                ||compareVersion(numericBuild(current),m.minOrbita())<0||compareVersion(numericBuild(current),m.maxOrbita())>0
                ||("update".equals(m.kind())&&(!"orbita".equals(m.id())||!newer(m.version(),current)))
                ||("plugin".equals(m.kind())&&("orbita".equals(m.id())||m.entrypoint()==null||!m.entrypoint().matches("[A-Za-z0-9_/-]+[A-Za-z0-9_.-]*\\.jar")||Arrays.stream(m.entrypoint().split("/")).anyMatch(x->x.isEmpty()||x.equals("..")||x.equals(".")))))throw new IOException("Несовместимый манифест, канал, платформа или зависимости");
            version(m.version());
        } catch(IllegalArgumentException|NullPointerException ex){throw new IOException("Некорректный манифест",ex);}
    }
    private static byte[] small(ZipFile zip,String name,int max)throws IOException{
        var e=zip.getEntry(name);if(e==null||e.isDirectory()||e.getSize()<0||e.getSize()>max)throw new IOException("Нет допустимого "+name);
        try(var in=zip.getInputStream(e)){byte[] b=in.readNBytes(max+1);if(b.length>max||b.length!=e.getSize())throw new IOException("Размер "+name);return b;}
    }
    private static void copy(InputStream in,OutputStream out,long limit)throws IOException{
        byte[] b=new byte[65536];long n=0;int count;
        while((count=in.read(b))!=-1){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Операция отменена");n+=count;if(n>limit)throw new IOException("Лимит размера пакета");out.write(b,0,count);}
    }
    private static void unpack(Path archive,Path dest)throws IOException{
        Map<String,Boolean> seen=new HashMap<>();Set<String> explicit=new HashSet<>();Map<String,String> spellings=new HashMap<>();long total=0;int entries=0;
        try(ZipFile zip=new ZipFile(archive.toFile())){
            var all=zip.entries();
            while(all.hasMoreElements()){
                var e=all.nextElement();if(++entries>MAX_ENTRIES)throw new IOException("Слишком много элементов");
                String name=e.getName();boolean dir=e.isDirectory();if(dir)name=name.substring(0,name.length()-1);
                if(name.isEmpty()||name.length()>512||name.contains("\\")||name.startsWith("/")||name.contains(":"))throw new IOException("Недопустимый путь ZIP");
                String[] parts=name.split("/",-1);String prefix="";
                for(int i=0;i<parts.length;i++){
                    String part=parts[i];if(part.isBlank()||part.equals(".")||part.equals("..")||part.endsWith(".")||part.endsWith(" ")||part.matches("(?i)(CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])(\\..*)?")||part.chars().anyMatch(c->Character.isISOControl(c)||"<>\"|?*".indexOf(c)>=0))throw new IOException("Недопустимое имя ZIP");
                    prefix+=(i==0?"":"/")+part;String key=java.text.Normalizer.normalize(prefix,java.text.Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
                    String oldName=spellings.putIfAbsent(key,prefix);if(oldName!=null&&!oldName.equals(prefix))throw new IOException("Конфликт имён ZIP");
                    boolean directory=i<parts.length-1||dir;Boolean prior=seen.putIfAbsent(key,directory);
                    if(prior!=null&&(!prior||!directory))throw new IOException("Конфликт путей ZIP");
                    if(i==parts.length-1&&!explicit.add(key))throw new IOException("Повтор пути ZIP");
                }
                Path target=dest.resolve(name).normalize();if(!target.startsWith(dest))throw new IOException("Путь вне пакета");
                if(dir){Files.createDirectories(target);continue;}
                long size=e.getSize();if(size<0||size>EXPANDED-total)throw new IOException("Лимит распаковки");
                Files.createDirectories(target.getParent());
                try(var in=zip.getInputStream(e);var out=Files.newOutputStream(target,StandardOpenOption.CREATE_NEW)){copy(in,out,size);}
                if(Files.size(target)!=size)throw new IOException("Размер распакованного файла не совпадает");total+=size;
            }
        }
        if(entries==0||total==0)throw new IOException("Пустой пакет");
    }
    private static Manifest verifiedManifest(byte[] data,byte[] sig,PublicKey key,String current,String channel,String expected)
            throws IOException,GeneralSecurityException {
        Signature verifier=Signature.getInstance("Ed25519");
        verifier.initVerify(key);
        verifier.update(data);
        if(!verifier.verify(sig))throw new SignatureException("Подпись пакета не подтверждена");
        Manifest manifest=JSON.readValue(data,Manifest.class);
        validate(manifest,current,channel);
        if(expected!=null&&(!"update".equals(manifest.kind())||!expected.equals(manifest.version())))
            throw new IOException("Пакет не соответствует выбранному обновлению "+expected);
        return manifest;
    }

    boolean hasVerifiedUpdate(String expected,PublicKey key,String current,String channel)
            throws IOException,GeneralSecurityException {
        version(expected);
        synchronized(STORE_LOCK){
            checkRoot();
            Path family=root.resolve("orbita"),slot=family.resolve(expected);
            if(Files.notExists(family,LinkOption.NOFOLLOW_LINKS))return false;
            if(!Files.isDirectory(family,LinkOption.NOFOLLOW_LINKS))throw new IOException("Недоступный каталог обновлений");
            if(Files.notExists(slot,LinkOption.NOFOLLOW_LINKS))return false;
            if(!Files.isDirectory(slot,LinkOption.NOFOLLOW_LINKS))throw new IOException("Недоступная версия обновления");
            Manifest manifest=verifiedManifest(boundedFile(slot.resolve("manifest.json"),65536),
                boundedFile(slot.resolve("manifest.sig"),128),key,current,channel,expected);
            if(!Arrays.equals(key.getEncoded(),boundedFile(slot.resolve("publisher.der"),4096))
                    ||!Arrays.equals(fingerprint(key).getBytes(java.nio.charset.StandardCharsets.US_ASCII),
                        boundedFile(slot.resolve("signer"),64)))
                throw new SignatureException("Изменился ключ издателя");
            Path payload=slot.resolve("payload.zip");
            if(!Files.isRegularFile(payload,LinkOption.NOFOLLOW_LINKS)||Files.size(payload)>LIMIT
                    ||!Disk.hash(payload).equals(manifest.sha256()))
                throw new IOException("Сохранённое обновление повреждено. Удалите пакет "+expected+" и повторите проверку.");
            return true;
        }
    }

    Slot stageUpdate(Path bundle,PublicKey key,String current,String channel,String expected)throws IOException,GeneralSecurityException{
        version(expected);
        return stage(bundle,key,current,channel,expected);
    }
    Slot stage(Path bundle,PublicKey key,String current,String channel)throws IOException,GeneralSecurityException{
        return stage(bundle,key,current,channel,null);
    }
    private Slot stage(Path bundle,PublicKey key,String current,String channel,String expected)throws IOException,GeneralSecurityException{ synchronized(STORE_LOCK){
        checkRoot();if(!Files.isRegularFile(bundle,LinkOption.NOFOLLOW_LINKS)||Files.size(bundle)>LIMIT)throw new IOException("Недопустимый размер пакета");
        Path temp=Files.createTempDirectory(root,".incoming-");
        try(ZipFile zip=new ZipFile(bundle.toFile())){
            if(zip.size()!=3||!zip.stream().map(ZipEntry::getName).collect(java.util.stream.Collectors.toSet()).equals(Set.of("manifest.json","manifest.sig","payload.zip")))throw new IOException("Ожидаются manifest.json, manifest.sig, payload.zip");
            byte[] data=small(zip,"manifest.json",65536),sig=small(zip,"manifest.sig",128);
            Manifest manifest=verifiedManifest(data,sig,key,current,channel,expected);
            Path payload=temp.resolve("payload.zip");var entry=zip.getEntry("payload.zip");
            if(entry.isDirectory()||entry.getSize()<0||entry.getSize()>LIMIT)throw new IOException("Недопустимый payload");
            try(var in=zip.getInputStream(entry);var out=Files.newOutputStream(payload,StandardOpenOption.CREATE_NEW)){copy(in,out,LIMIT);}
            if(!Disk.hash(payload).equals(manifest.sha256()))throw new IOException("Контрольная сумма пакета не совпадает");
            Path content=Files.createDirectory(temp.resolve("content"));unpack(payload,content);
            if("plugin".equals(manifest.kind())&&!Files.isRegularFile(content.resolve(manifest.entrypoint()),LinkOption.NOFOLLOW_LINKS))throw new IOException("Нет JAR запуска");
            String signer=fingerprint(key);
            Path family=root.resolve(manifest.id());
            if(!Files.exists(family,LinkOption.NOFOLLOW_LINKS))Files.createDirectory(family);
            if(!Files.isDirectory(family,LinkOption.NOFOLLOW_LINKS))throw new IOException("Недоступный каталог приложения");
            // A previously installed ID cannot silently change its signer.
            try(var paths=Files.list(family)){
                for(Path existing:paths.toList()){
                    if(!Files.isDirectory(existing,LinkOption.NOFOLLOW_LINKS))throw new IOException("Неизвестный объект в каталоге пакетов");
                    Path signerFile=existing.resolve("signer");
                    if(!Files.isRegularFile(signerFile,LinkOption.NOFOLLOW_LINKS)||Files.size(signerFile)!=64||!Files.readString(signerFile).equals(signer))throw new IOException("Изменился ключ издателя");
                }
            }
            Path target=family.resolve(manifest.version());
            if(Files.exists(target,LinkOption.NOFOLLOW_LINKS))throw new IOException("Версия уже сохранена; повторной установки нет");
            Files.write(temp.resolve("manifest.json"),data);Files.write(temp.resolve("manifest.sig"),sig);Files.writeString(temp.resolve("signer"),signer);Files.write(temp.resolve("publisher.der"),key.getEncoded());
            Files.move(temp,target,StandardCopyOption.ATOMIC_MOVE);
            return new Slot(manifest,signer,target,Files.size(target.resolve("payload.zip")));
        }finally{if(Files.exists(temp,LinkOption.NOFOLLOW_LINKS))removeTree(temp);}
    }}
    synchronized List<Slot> list()throws IOException {
        checkRoot();List<Slot> result=new ArrayList<>();
        try(var families=Files.list(root)){
            for(Path family:families.toList()){
                if(!family.getFileName().toString().matches("[a-z][a-z0-9-]{0,62}")||!Files.isDirectory(family,LinkOption.NOFOLLOW_LINKS))continue;
                try(var slots=Files.list(family)){
                    for(Path slot:slots.toList()){
                        if(!Files.isDirectory(slot,LinkOption.NOFOLLOW_LINKS))continue;
                        Path mf=slot.resolve("manifest.json"),sf=slot.resolve("signer");
                        if(!Files.isRegularFile(mf,LinkOption.NOFOLLOW_LINKS)||Files.size(mf)>65536||!Files.isRegularFile(sf,LinkOption.NOFOLLOW_LINKS)||Files.size(sf)!=64)continue;
                        Manifest m;
                        try{m=JSON.readValue(boundedFile(mf,65536),Manifest.class);validate(m,WorkspaceBrand.BUILD,m.channel());}catch(IOException|RuntimeException ex){continue;}
                        if(m.version()!=null&&m.version().matches("(0|[1-9][0-9]{0,5})\\.(0|[1-9][0-9]{0,5})\\.(0|[1-9][0-9]{0,5})")&&family.getFileName().toString().equals(m.id())&&slot.getFileName().toString().equals(m.version())){Path payload=slot.resolve("payload.zip");if(Files.isRegularFile(payload,LinkOption.NOFOLLOW_LINKS)&&Files.size(payload)<=LIMIT)result.add(new Slot(m,Files.readString(sf),slot,Files.size(payload)));}
                    }
                }
            }
        }
        result.sort(Comparator.comparing((Slot x)->x.manifest().id()).thenComparing(x->x.manifest().version(),(a,b)->compareVersion(b,a)));return List.copyOf(result);
    }
    void remove(Slot slot)throws IOException{
        synchronized(STORE_LOCK){
            checkRoot();
            Path target=slot.path().toAbsolutePath().normalize();
            if(!target.equals(root.resolve(slot.manifest().id()).resolve(slot.manifest().version()))||!target.startsWith(root)||target.getNameCount()!=root.getNameCount()+2
                ||!Files.isDirectory(target,LinkOption.NOFOLLOW_LINKS)||!Files.isDirectory(target.getParent(),LinkOption.NOFOLLOW_LINKS))throw new IOException("Недоступная версия");
            if(!list().contains(slot))throw new IOException("Пакет изменён; обновите список");
            Path removed=root.resolve(".removed-"+UUID.randomUUID());
            Files.move(target,removed,StandardCopyOption.ATOMIC_MOVE);
            // Data is never in the slot; only the chosen immutable package is removed.
            removeTree(removed);
        }
    }
    Process launch(Slot slot,Path dataRoot,String current)throws IOException,GeneralSecurityException{
        synchronized(STORE_LOCK){
            checkRoot();
            Path path=slot.path().toAbsolutePath().normalize();
            if(!path.equals(root.resolve(slot.manifest().id()).resolve(slot.manifest().version()))||!Files.isDirectory(path,LinkOption.NOFOLLOW_LINKS)||!Files.isDirectory(path.getParent(),LinkOption.NOFOLLOW_LINKS))throw new IOException("Недоступная версия");
            PublicKey key=publicKey(path.resolve("publisher.der"));
            if(!fingerprint(key).equals(slot.signer()))throw new SignatureException("Изменился ключ издателя");
            byte[] data=boundedFile(path.resolve("manifest.json"),65536),sig=boundedFile(path.resolve("manifest.sig"),128);
            Signature check=Signature.getInstance("Ed25519");check.initVerify(key);check.update(data);
            if(!check.verify(sig))throw new SignatureException("Неверная подпись");
            Manifest m=JSON.readValue(data,Manifest.class);validate(m,current,slot.manifest().channel());
            if(!m.equals(slot.manifest())||!"plugin".equals(m.kind()))throw new IOException("Это не выбранное расширение");
            Path source=path.resolve("payload.zip");
            if(!Files.isRegularFile(source,LinkOption.NOFOLLOW_LINKS)||Files.size(source)>LIMIT)throw new IOException("Пакет повреждён");
            Path run=Files.createTempDirectory(root,".run-");
            boolean started=false;
            try{
                Path snapshot=run.resolve("payload.zip");
                try(var in=Files.newInputStream(source,LinkOption.NOFOLLOW_LINKS);var out=Files.newOutputStream(snapshot,StandardOpenOption.CREATE_NEW)){copy(in,out,LIMIT);}
                if(!Disk.hash(snapshot).equals(m.sha256()))throw new IOException("Пакет повреждён");
                Path content=Files.createDirectory(run.resolve("content"));unpack(snapshot,content);
                Path jar=content.resolve(m.entrypoint());
                if(!Files.isRegularFile(jar,LinkOption.NOFOLLOW_LINKS))throw new IOException("Нет JAR запуска");
                Path dataDir=Disk.directory(dataRoot.toFile(),dataRoot.resolve(m.id()).toFile()).toPath();
                String binary=System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("win")?"java.exe":"java";
                Path java=Path.of(System.getProperty("java.home"),"bin",binary);
                ProcessBuilder builder=new ProcessBuilder(java.toString(),"-jar",jar.toString()).directory(content.toFile());
                cleanPluginEnvironment(builder.environment());
                builder.environment().put("ORBITA_PLUGIN_DATA",dataDir.toAbsolutePath().toString());
                builder.redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD);
                Process process=builder.start();process.getOutputStream().close();started=true;
                process.onExit().thenRun(()->{try{removeTree(run);}catch(IOException ignored){System.err.println("Не удалось удалить временный каталог расширения");}});
                return process;
            }finally{if(!started)removeTree(run);}
        }
    }
    static void cleanPluginEnvironment(Map<String,String> environment){
        environment.keySet().removeIf(name->{
            String key=name.toUpperCase(Locale.ROOT);
            return key.startsWith("ORBITA_")||key.startsWith("JW_")||key.startsWith("GITHUB_")
                ||key.startsWith("GH_")||Set.of("JAVA_TOOL_OPTIONS","JDK_JAVA_OPTIONS","_JAVA_OPTIONS").contains(key);
        });
    }
    private static byte[] boundedFile(Path p,int limit)throws IOException{
        if(!Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)||Files.size(p)>limit)throw new IOException("Некорректный файл пакета");
        try(var in=Files.newInputStream(p,LinkOption.NOFOLLOW_LINKS)){byte[] b=in.readNBytes(limit+1);if(b.length>limit)throw new IOException("Лимит файла");return b;}
    }
    private static void removeTree(Path p)throws IOException{
        try(var stream=Files.walk(p)){for(Path x:stream.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(x);}
    }
}
