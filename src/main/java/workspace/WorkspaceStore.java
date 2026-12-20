package workspace;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import ru.javajournal.core.api.TopAcademySource;
import ru.javajournal.core.model.Homework;

final class WorkspaceStore {
    final Path root;
    private final Properties index = new Properties();
    private final Path indexFile;
    private volatile Map<Path,String> tagSnapshot=Map.of();
    private volatile Map<String,String> indexSnapshot=Map.of();
    private static final com.fasterxml.jackson.databind.ObjectMapper HOMEWORK_MAPPER=homeworkMapper();
    WorkspaceStore(Path root) throws IOException {
        this.root=root.toAbsolutePath().normalize();
        Disk.directory(this.root.toFile(),this.root.toFile());
        Path meta=Disk.directory(this.root.toFile(),this.root.resolve(".journal").toFile()).toPath();
        indexFile=meta.resolve("index.properties");
        if(Files.isRegularFile(indexFile,LinkOption.NOFOLLOW_LINKS)) try(var in=Files.newInputStream(indexFile)){index.load(in);}
        boolean changed=false;for(String k:index.stringPropertyNames())if(k.startsWith("value.tag.")){String original=index.getProperty(k);String converted=neutralTag(original);if(!original.equals(converted)){index.setProperty("legacy."+k,original);index.setProperty(k,converted);changed=true;}}if(changed)save();else rebuildTagSnapshot();
    }
    private static com.fasterxml.jackson.databind.ObjectMapper homeworkMapper(){
        var module=new com.fasterxml.jackson.databind.module.SimpleModule();
        module.addSerializer(java.time.LocalDate.class,new com.fasterxml.jackson.databind.JsonSerializer<java.time.LocalDate>(){
            @Override public void serialize(java.time.LocalDate value,com.fasterxml.jackson.core.JsonGenerator out,com.fasterxml.jackson.databind.SerializerProvider provider)throws IOException{out.writeString(value.toString());}});
        module.addDeserializer(java.time.LocalDate.class,new com.fasterxml.jackson.databind.JsonDeserializer<java.time.LocalDate>(){
            @Override public java.time.LocalDate deserialize(com.fasterxml.jackson.core.JsonParser in,com.fasterxml.jackson.databind.DeserializationContext context)throws IOException{try{return java.time.LocalDate.parse(in.getValueAsString());}catch(RuntimeException e){throw new IOException("Некорректная дата в кэше заданий",e);}}});
        return new com.fasterxml.jackson.databind.ObjectMapper().registerModule(module);
    }
    synchronized List<Homework> cachedHomework()throws IOException {
        Path file=root.resolve(".journal/homework-cache.json");if(!Files.exists(file,LinkOption.NOFOLLOW_LINKS))return AcademicStore.open(root).cachedHomework();if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)||Files.size(file)>32L*1024*1024)throw new IOException("Недоступен кэш заданий");
        return List.copyOf(Arrays.asList(HOMEWORK_MAPPER.readValue(file.toFile(),Homework[].class)));
    }
    synchronized void saveHomework(List<Homework> tasks)throws IOException {
        Path file=root.resolve(".journal/homework-cache.json"),temp=Files.createTempFile(file.getParent(),"homework-",".part");try{HOMEWORK_MAPPER.writeValue(temp.toFile(),tasks);if(Files.size(temp)>32L*1024*1024)throw new IOException("Кэш заданий слишком велик");try{Files.move(temp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}catch(AtomicMoveNotSupportedException e){Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING);}}finally{Files.deleteIfExists(temp);}
    }
    static String neutralTag(String value){return switch(value){case "На проверке"->"custom:#dca36d:Оранжевая";case "Выполнено"->"custom:#8bb59b:Зелёная";case "Сдать сегодня"->"custom:#d6cb81:Жёлтая";default->value;};}
    synchronized void mark(String kind,Path path,String value)throws IOException {
        if(!Set.of("pin","recent","tag").contains(kind)||FileOperations.protectedPath(root,path))throw new IOException("Недопустимый путь");
        String rel=root.relativize(path).toString();
        for(String k:new ArrayList<>(index.stringPropertyNames()))if(k.startsWith(kind+".")&&rel.equals(index.getProperty(k))){index.remove(k);index.remove("value."+k);}
        if(value!=null){if(kind.equals("tag"))value=neutralTag(value);String k=kind+"."+Disk.key(rel);index.setProperty(k,rel);index.setProperty("value."+k,value);}save();if(!kind.equals("recent"))ChangeJournal.add(root,kind.equals("pin")?"Закрепление":"Метка",rel);
    }
    synchronized void reorderPins(List<Path> order)throws IOException{var pins=marks("pin");if(!pins.keySet().equals(new HashSet<>(order)))throw new IOException("Список закреплённых изменился");Map<Path,String> keys=new HashMap<>();for(String k:index.stringPropertyNames())if(k.startsWith("pin.")){Path p=known(k);if(p!=null)keys.put(p,k);}long now=System.currentTimeMillis()-order.size();for(int i=0;i<order.size();i++)index.setProperty("value."+keys.get(order.get(i)),Long.toString(now+i));save();}
    synchronized Map<Path,String> marks(String kind){Map<Path,String> out=new LinkedHashMap<>();for(String k:index.stringPropertyNames())if(k.startsWith(kind+".")){Path p=known(k);if(p!=null)out.put(p,index.getProperty("value."+k,""));}return out;}
    synchronized List<Path> recentFiles(){
        return marks("recent").entrySet().stream()
            .filter(e->!FileOperations.protectedPath(root,e.getKey()) && Files.isRegularFile(e.getKey(),LinkOption.NOFOLLOW_LINKS))
            .sorted(Comparator.<Map.Entry<Path,String>>comparingLong(e->{
                try{return Long.parseLong(e.getValue());}catch(NumberFormatException ignored){return Long.MIN_VALUE;}
            }).reversed().thenComparing(Map.Entry::getKey))
            .limit(100).map(Map.Entry::getKey).toList();
    }
    Map<Path,String> tagsForListing(){return tagSnapshot;}
    private void rebuildTagSnapshot(){Map<Path,String> tags=new HashMap<>();for(String k:index.stringPropertyNames())if(k.startsWith("tag.")){Path p=root.resolve(index.getProperty(k)).normalize();if(p.startsWith(root)&&!p.startsWith(root.resolve(".journal")))tags.put(p,index.getProperty("value."+k,""));}tagSnapshot=Map.copyOf(tags);Map<String,String> snapshot=new HashMap<>();for(String k:index.stringPropertyNames())snapshot.put(k,index.getProperty(k));indexSnapshot=Map.copyOf(snapshot);}
    synchronized void save() throws IOException {
        Path temp=Files.createTempFile(indexFile.getParent(),"index-",".part");
        try {try(var out=Files.newOutputStream(temp)){index.store(out,"Орбита");}
            try{Files.move(temp,indexFile,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException e){Files.move(temp,indexFile,StandardCopyOption.REPLACE_EXISTING);}
        } finally {Files.deleteIfExists(temp);}
        rebuildTagSnapshot();
    }
    synchronized Path known(String key) {return validateKnown(index.getProperty(key));}
    private Path validateKnown(String s) {
        if(s==null)return null;
        Path p=root.resolve(s).normalize();
        try { return p.startsWith(root)&&Files.exists(p,LinkOption.NOFOLLOW_LINKS)&&!Files.isSymbolicLink(p)&&p.toRealPath().startsWith(root.toRealPath())?p:null; }
        catch(IOException e){return null;}
    }
    Map<Path,String> marksForDisplay(String kind){var snapshot=indexSnapshot;Map<Path,String> out=new LinkedHashMap<>();for(var e:snapshot.entrySet())if(e.getKey().startsWith(kind+".")){Path p=validateKnown(e.getValue());if(p!=null)out.put(p,snapshot.getOrDefault("value."+e.getKey(),""));}return out;}
    Path attachmentForDisplay(Homework task,Homework.Attachment attachment,boolean mine){return validateKnown(indexSnapshot.get("attachment."+Disk.key(task.id()+"|"+task.subject()+"|"+mine+"|"+attachment.url())));}
    List<Path> boundPathsForDisplay(String taskId){var snapshot=indexSnapshot;List<Path> result=new ArrayList<>();for(var e:snapshot.entrySet())if(e.getKey().startsWith("bindingId.")&&taskId.equals(e.getValue())){String value=snapshot.get("binding."+e.getKey().substring(10));if(value!=null){Path path=root.resolve(value).normalize();if(path.startsWith(root)&&!path.startsWith(root.resolve(".journal")))result.add(path);}}return List.copyOf(result);}
    synchronized List<Path> boundPaths(String taskId){List<Path> result=new ArrayList<>();for(String k:index.stringPropertyNames())if(k.startsWith("bindingId.")&&taskId.equals(index.getProperty(k))){String value=index.getProperty("binding."+k.substring(10));if(value!=null){Path path=root.resolve(value).normalize();if(path.startsWith(root)&&!path.startsWith(root.resolve(".journal")))result.add(path);}}return List.copyOf(result);}
    synchronized void bind(Path path,Homework task) throws IOException {
        indexBinding(path,task);
        save();
    }
    private void indexBinding(Path path,Homework task){
        String key=Disk.key(task.id()+"|"+root.relativize(path));
        index.setProperty("binding."+key,root.relativize(path).toString());
        index.setProperty("bindingId."+key,task.id());
        index.setProperty("bindingSubject."+key,task.subject());
    }
    void moved(Path from, Path to) throws IOException {moved(from,to,null);}
    void moved(Path from,Path to,Homework task)throws IOException {
        synchronized(this){
            updatePaths(from,to);
            if(task!=null)indexBinding(to,task);
            save();
        }
        if(Files.isRegularFile(root.resolve(".journal/versions/index.json"),LinkOption.NOFOLLOW_LINKS))new VersionStore(root).moved(from,to);
    }
    private void updatePaths(Path from,Path to){
        for(String k:index.stringPropertyNames()){
            if(!k.startsWith("attachment.")&&!k.startsWith("binding.")&&!k.startsWith("group.")&&!k.startsWith("pin.")&&!k.startsWith("recent.")&&!k.startsWith("tag."))continue;
            Path p=root.resolve(index.getProperty(k)).normalize();
            if(p.startsWith(from))index.setProperty(k,root.relativize(to.resolve(from.relativize(p))).toString());
        }
    }
    synchronized void removed(Path from) throws IOException {
        for(String k:index.stringPropertyNames()){
            if(!k.startsWith("attachment.")&&!k.startsWith("binding.")&&!k.startsWith("group.")&&!k.startsWith("pin.")&&!k.startsWith("recent.")&&!k.startsWith("tag."))continue;
            if(!root.resolve(index.getProperty(k)).normalize().startsWith(from))continue;
            index.remove(k);index.remove("value."+k);
            if(k.startsWith("attachment."))index.remove("sha."+k);
            if(k.startsWith("binding.")){String id=k.substring("binding.".length());index.remove("bindingId."+id);index.remove("bindingSubject."+id);}
        }
        save();
    }
    synchronized Path group(Path base, Homework task, boolean mine) throws IOException {
        String key="group."+Disk.key(task.id()+"|"+task.subject()+"|"+mine);
        Path prior=known(key); if(prior!=null&&Files.isDirectory(prior))return prior;
        Path desired=base.resolve(WorkspaceRules.safeName(task.title()));
        if(Files.exists(desired,LinkOption.NOFOLLOW_LINKS)) desired=Disk.unique(base,WorkspaceRules.safeName(task.title()));
        Disk.directory(root.toFile(),desired.toFile()); index.setProperty(key,root.relativize(desired).toString());save();return desired;
    }
    synchronized Path attachmentPath(Homework task,Homework.Attachment attachment,boolean mine){return known("attachment."+Disk.key(task.id()+"|"+task.subject()+"|"+mine+"|"+attachment.url()));}
    private final Object[] attachmentLocks = java.util.stream.IntStream.range(0,64).mapToObj(i->new Object()).toArray();
    String download(TopAcademySource source,Homework task,Homework.Attachment attachment,boolean mine,boolean rename,boolean group) throws IOException {
        String key = task.id()+"|"+task.subject()+"|"+mine+"|"+attachment.url();
        synchronized(attachmentLocks[Math.floorMod(key.hashCode(),attachmentLocks.length)]) {
            return downloadLocked(source,task,attachment,mine,rename,group);
        }
    }
    private String downloadLocked(TopAcademySource source,Homework task,Homework.Attachment attachment,boolean mine,boolean rename,boolean group) throws IOException {
        String key="attachment."+Disk.key(task.id()+"|"+task.subject()+"|"+mine+"|"+attachment.url());
        DownloadPort port=new DownloadPort(){
            private Path stage;
            public String existingResult() throws IOException {
                Path prior=known(key);
                if(prior==null||!Files.isRegularFile(prior,LinkOption.NOFOLLOW_LINKS))return "";
                String hash; synchronized(WorkspaceStore.this){hash=index.getProperty("sha."+key, "");}
                return (hash.equals(Disk.hash(prior))?"Пропущено: ":"Локально изменён, сохранён: ")+prior.getFileName();
            }
            public File groupedDirectory(File base)throws IOException{return WorkspaceStore.this.group(base.toPath(),task,mine).toFile();}
            public File fetch()throws IOException{
                stage=Files.createTempDirectory(indexFile.getParent(),"download-");
                if(source!=null)return Disk.fetch(source,attachment.url(),attachment.name(),stage.toFile());
                String name=attachment.name().isBlank()?"material.txt":WorkspaceRules.safeName(attachment.name());
                Path downloaded=stage.resolve(name);
                // Preserve the historical demo fixture bytes for content-based duplicate detection.
                Files.writeString(downloaded,"# Демонстрационный материал\n# "+task.title()+"\nprint('Personal Workspace')\n");
                return downloaded.toFile();
            }
            public String originalName(File file){return file.getName();}
            public String publish(File file,File target,String name)throws IOException{
                String contentHash=Disk.hash(file.toPath());
                Path section=WorkspaceRules.section(root.toFile(),task.subject(),mine).toPath();
                Path duplicate=AttachmentDuplicates.find(section,file.toPath(),contentHash);
                synchronized(WorkspaceStore.this) {
                if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Скачивание отменено");
                if(duplicate!=null&&Files.isRegularFile(duplicate,LinkOption.NOFOLLOW_LINKS)&&contentHash.equals(Disk.hash(duplicate))){
                    index.setProperty(key,root.relativize(duplicate).toString());index.setProperty("sha."+key,contentHash);save();
                    return "Пропущено: "+duplicate.getFileName();
                }
                Path folder=Disk.directory(root.toFile(),target).toPath();
                int dot=name.lastIndexOf('.');String ext=dot>0?name.substring(dot):"";
                String stem=dot>0?name.substring(0,dot):name;
                Path dest=Disk.unique(folder,WorkspaceRules.safeName(stem)+ext);
                Files.move(file.toPath(),dest);
                index.setProperty(key,root.relativize(dest).toString());index.setProperty("sha."+key,contentHash);save();
                return "Скачано: "+dest.getFileName();
                }
            }
            public void finish()throws IOException{if(stage!=null){try(var list=Files.list(stage)){for(Path p:list.toList())Files.deleteIfExists(p);}Files.deleteIfExists(stage);}}
        };
        return DownloadService.download(port,root.toFile(),task.subject(),task.title(),mine,rename,group);
    }
}
