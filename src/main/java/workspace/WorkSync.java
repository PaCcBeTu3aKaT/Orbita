package workspace;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Append-only per-file revisions. No remote deletion or last-writer-wins replacement. */
final class WorkSync {
    static final String FOLDER="Синхронизация файлов - не удалять";
    private static final ObjectMapper JSON=new ObjectMapper();
    record Revision(String id,String path,String hash,long size,List<String> parents){}
    record Base(String hash,List<String> ids){}
    record State(Map<String,Base> files,Set<String> seen){}
    record Result(int uploaded,int downloaded,List<String> conflicts,int missing) {
        @Override public String toString(){return "Синхронизация: отправлено "+uploaded+", получено "+downloaded+", конфликтов "+conflicts.size()+", локально удалено "+missing;}
    }
    private final Path root,meta,cache,stateFile;
    private final ProfileRevisions.Storage remote;
    WorkSync(Path root,String scope,ProfileRevisions.Storage remote)throws IOException{
        this.root=root.toAbsolutePath().normalize();this.remote=remote;
        meta=Disk.directory(this.root.toFile(),this.root.resolve(".journal/work-sync-"+Disk.key(scope).substring(0,20)).toFile()).toPath();
        cache=Disk.directory(this.root.toFile(),meta.resolve("revisions").toFile()).toPath();stateFile=meta.resolve("state.json");
    }
    private static void write(Path file,Object value)throws IOException{
        Path temp=Files.createTempFile(file.getParent(),".sync-",".part");try{JSON.writeValue(temp.toFile(),value);if(Files.size(temp)>16L*1024*1024)throw new IOException("Индекс синхронизации превышает допустимый размер");Files.move(temp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}finally{Files.deleteIfExists(temp);}
    }
    private State state()throws IOException{
        if(!Files.exists(stateFile,LinkOption.NOFOLLOW_LINKS))return new State(Map.of(),Set.of());
        if(!Files.isRegularFile(stateFile,LinkOption.NOFOLLOW_LINKS)||Files.size(stateFile)>16L*1024*1024)throw new IOException("Индекс синхронизации недоступен");return JSON.readValue(stateFile.toFile(),State.class);
    }
    private static boolean hash(String s){return s!=null&&s.matches("[0-9a-f]{64}");}
    private static void validate(Revision r)throws IOException{
        if(r.id()==null||!r.id().matches("[0-9a-f-]{36}")||!hash(r.hash())||r.size()<0||!SyncPaths.allowed(r.path())||r.parents()==null||r.parents().size()>100||new HashSet<>(r.parents()).size()!=r.parents().size())throw new IOException("Некорректная облачная ревизия");
    }
    private Revision readRevision(FileProvider.Entry e)throws IOException{
        String name=e.name(),checksum=name.substring(2,name.length()-5);if(!hash(checksum)||e.folder()||e.size()>65536)throw new IOException("Некорректный файл ревизии");
        Path p=cache.resolve(name);
        if(Files.isSymbolicLink(p))throw new IOException("Недопустимый путь кэша ревизии");
        if(Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)&&Files.size(p)<=65536&&Disk.hash(p).equals(checksum)){
            Revision r=JSON.readValue(p.toFile(),Revision.class);validate(r);return r;
        }
        // Never install a partial or unverified download into the persistent cache.
        Path stage=Files.createTempDirectory(cache,"revision-");
        try{
            Path data=stage.resolve("manifest.json");remote.download(e,data);
            if(!Files.isRegularFile(data,LinkOption.NOFOLLOW_LINKS)||Files.size(data)>65536||!Disk.hash(data).equals(checksum))throw new IOException("Ревизия повреждена: "+name);
            Revision r=JSON.readValue(data.toFile(),Revision.class);validate(r);
            Files.move(data,p,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);return r;
        }finally{PreviewProcess.removeTree(stage);}
    }
    private static Map<String,List<Revision>> heads(Map<String,Revision> revisions)throws IOException{
        var parents=new HashSet<String>();for(var r:revisions.values())for(String id:r.parents()){
            Revision p=revisions.get(id);if(p==null||!p.path().equals(r.path())||id.equals(r.id()))throw new IOException("Отсутствует родитель облачной ревизии");parents.add(id);
        }
        // Kahn's algorithm also detects cycles; a corrupted history must never be applied.
        Map<String,Integer> degrees=new HashMap<>();Map<String,List<String>> children=new HashMap<>();ArrayDeque<String> queue=new ArrayDeque<>();
        for(var r:revisions.values()){degrees.put(r.id(),r.parents().size());if(r.parents().isEmpty())queue.add(r.id());for(String p:r.parents())children.computeIfAbsent(p,k->new ArrayList<>()).add(r.id());}
        int visited=0;while(!queue.isEmpty()){String id=queue.remove();visited++;for(String child:children.getOrDefault(id,List.of()))if(degrees.merge(child,-1,Integer::sum)==0)queue.add(child);}
        if(visited!=revisions.size())throw new IOException("Цикл облачных ревизий");
        Map<String,List<Revision>> result=new TreeMap<>();for(var r:revisions.values())if(!parents.contains(r.id()))result.computeIfAbsent(r.path(),k->new ArrayList<>()).add(r);return result;
    }
    // Network transfers use private staging files. Recheck live paths under the
    // workspace lock because a rename may have completed during a transfer.
    private void checkLocal(Path file)throws IOException{
        String name=root.relativize(file).toString().replace(File.separatorChar,'/');
        if(!SyncPaths.resolve(root,name).equals(file))throw new IOException("Локальный путь изменился");
        for(Path p=file.getParent();p!=null&&p.startsWith(root);p=p.getParent())
            if(Files.exists(p.resolve(".git"),LinkOption.NOFOLLOW_LINKS))throw new IOException("Файл находится в Git-проекте");
    }
    private Revision publish(Object gate,String name,Path local,String checksum,List<String> parents,Map<String,FileProvider.Entry> entries)throws IOException{
        Path tmp=Files.createTempDirectory(meta,"upload-");try{
            Path data=tmp.resolve("data");
            synchronized(gate){
                checkLocal(local);
                Files.copy(local,data,LinkOption.NOFOLLOW_LINKS);
                if(!Disk.hash(data).equals(checksum)||!Files.isRegularFile(local,LinkOption.NOFOLLOW_LINKS)||!Disk.hash(local).equals(checksum))throw new IOException("Файл изменился во время синхронизации: "+name);
            }
            String blob="b-"+checksum;if(!entries.containsKey(blob)){remote.upload(data,blob);entries.put(blob,new FileProvider.Entry("",blob,false,Files.size(data),"","",false));}
            Revision rev=new Revision(UUID.randomUUID().toString(),name,checksum,Files.size(data),List.copyOf(parents));Path manifest=tmp.resolve("revision.json");JSON.writeValue(manifest.toFile(),rev);String manifestName="r-"+Disk.hash(manifest)+".json";remote.upload(manifest,manifestName);Files.copy(manifest,cache.resolve(manifestName));return rev;
        }finally{PreviewProcess.removeTree(tmp);}
    }
    private void receive(Object gate,Revision r,Path target,String expected,Map<String,FileProvider.Entry> entries,VersionStore history)throws IOException{
        FileProvider.Entry blob=entries.get("b-"+r.hash());if(blob==null||blob.folder()||blob.size()!=r.size())throw new IOException("Объект облачной версии отсутствует");
        Path tmp=Files.createTempDirectory(meta,"download-");try{
            Path data=tmp.resolve("data");remote.download(blob,data);if(Files.size(data)!=r.size()||!Disk.hash(data).equals(r.hash()))throw new IOException("Контрольная сумма файла не совпадает");
            synchronized(gate){
                if(expected==null)target=SyncPaths.resolve(root,r.path());
                checkLocal(target);
                Disk.directory(root.toFile(),target.getParent().toFile());
                if(expected==null){
                    Files.move(data,target);
                }else{
                    if(!Files.isRegularFile(target,LinkOption.NOFOLLOW_LINKS)||!expected.equals(Disk.hash(target)))throw new IOException("Локальный файл изменился во время загрузки");
                    if(!history.save(target,"Перед облачным обновлением").hash().equals(expected)||!expected.equals(Disk.hash(target)))throw new IOException("Локальный файл изменился во время загрузки");
                    Files.move(data,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
                }
                history.save(target,"Получено из облака");
            }
        }finally{PreviewProcess.removeTree(tmp);}
    }
    private record Snapshot(Map<String,FileProvider.Entry> entries,Map<String,Revision> revisions,Map<String,List<Revision>> heads){}
    private Snapshot snapshot(State before)throws IOException{
        Map<String,FileProvider.Entry> entries=new HashMap<>();Map<String,Revision> revisions=new HashMap<>();
        for(var e:remote.entries()){
            if(!e.name().startsWith("r-")&&!e.name().startsWith("b-"))continue;
            if(entries.putIfAbsent(e.name(),e)!=null)throw new IOException("Дубликат облачного объекта");
            if(e.name().startsWith("r-")){if(!e.name().matches("r-[0-9a-f]{64}\\.json"))throw new IOException("Некорректное имя ревизии");var r=readRevision(e);if(revisions.putIfAbsent(r.id(),r)!=null)throw new IOException("Дубликат облачной ревизии");}
        }
        if(!revisions.keySet().containsAll(before.seen()))throw new IOException("Часть облачной истории исчезла. Восстановите папку из корзины; локальные файлы сохранены.");
        for(var r:revisions.values()){var e=entries.get("b-"+r.hash());if(e==null||e.folder()||e.size()!=r.size())throw new IOException("Часть облачных объектов отсутствует");}
        return new Snapshot(entries,revisions,heads(revisions));
    }
    record CloudVersion(Revision revision,boolean latest,boolean conflict){
        @Override public String toString(){return revision.path()+" - "+revision.hash().substring(0,12)+" - "+DownloadCenter.format(revision.size())+(conflict?" - конфликт":latest?" - актуальная":" - история");}
    }
    synchronized List<CloudVersion> versions()throws IOException{
        var snapshot=snapshot(state());Set<String> current=new HashSet<>();Set<String> conflictPaths=new HashSet<>();for(var entry:snapshot.heads().entrySet()){var hs=entry.getValue();for(var r:hs)current.add(r.id());if(hs.stream().map(Revision::hash).distinct().count()>1)conflictPaths.add(entry.getKey());}
        return snapshot.revisions().values().stream().map(r->new CloudVersion(r,current.contains(r.id()),current.contains(r.id())&&conflictPaths.contains(r.path()))).sorted(Comparator.comparing((CloudVersion v)->!v.conflict()).thenComparing(v->v.revision().path()).thenComparing(v->!v.latest()).thenComparing(v->v.revision().id())).toList();
    }
    synchronized void export(Revision revision,Path destination)throws IOException{
        var snapshot=snapshot(state());if(!revision.equals(snapshot.revisions().get(revision.id())))throw new IOException("Облачная версия изменилась");var blob=snapshot.entries().get("b-"+revision.hash());Path dest=destination.toAbsolutePath().normalize();if(Files.exists(dest,LinkOption.NOFOLLOW_LINKS))throw new FileAlreadyExistsException(dest.toString());Path tmp=Files.createTempDirectory(meta,"export-");try{Path data=tmp.resolve("data");remote.download(blob,data);if(Files.size(data)!=revision.size()||!Disk.hash(data).equals(revision.hash()))throw new IOException("Облачная версия повреждена");Files.copy(data,dest);}finally{PreviewProcess.removeTree(tmp);}
    }
    synchronized void acceptLocal(String name,Set<String> expectedHeads)throws IOException{
        State before=state();var snapshot=snapshot(before);var hs=snapshot.heads().getOrDefault(name,List.of());Set<String> ids=new HashSet<>(hs.stream().map(Revision::id).toList());if(!ids.equals(expectedHeads)||hs.stream().map(Revision::hash).distinct().count()<2)throw new IOException("Конфликт изменился; обновите список версий");
        Path local=SyncPaths.scan(root).get(name);if(local==null)throw new IOException("Сначала сохраните желаемую версию в рабочем пространстве");String checksum=Disk.hash(local);var history=new VersionStore(root);if(!history.save(local,"Перед разрешением облачного конфликта").hash().equals(checksum))throw new IOException("Файл изменился");
        Revision r=publish(this,name,local,checksum,ids.stream().sorted().toList(),snapshot.entries());var bases=new HashMap<>(before.files());bases.put(name,new Base(checksum,List.of(r.id())));var seen=new HashSet<>(snapshot.revisions().keySet());seen.add(r.id());write(stateFile,new State(bases,seen));
    }
    Result sync()throws IOException{return sync(this);}
    synchronized Result sync(Object gate)throws IOException{
        State before=state();Map<String,Base> bases=new HashMap<>(before.files());var snapshot=snapshot(before);var entries=snapshot.entries();var revisions=snapshot.revisions();var remoteHeads=snapshot.heads();Map<String,Path> local;
        synchronized(gate){local=SyncPaths.scan(root);}
        var paths=new TreeSet<String>();paths.addAll(local.keySet());paths.addAll(remoteHeads.keySet());
        SyncPaths.checkCollisions(paths);
        // Protect Git projects and paths that are directories on the other machine.
        for(String p:paths){Path dest=SyncPaths.resolve(root,p);
            if(Files.isDirectory(dest,LinkOption.NOFOLLOW_LINKS))throw new IOException("Облачный файл совпадает с локальной папкой: "+p);
            for(Path parent=dest.getParent();parent!=null&&parent.startsWith(root);parent=parent.getParent()){
                if(Files.exists(parent,LinkOption.NOFOLLOW_LINKS)&&!Files.isDirectory(parent,LinkOption.NOFOLLOW_LINKS))throw new IOException("Облачная папка совпадает с локальным файлом: "+p);
                if(Files.exists(parent.resolve(".git"),LinkOption.NOFOLLOW_LINKS))throw new IOException("Облачный файл пересекается с локальным Git-проектом: "+p);
            }
        }
        var history=new VersionStore(root);int up=0,down=0,missing=0;List<String> conflicts=new ArrayList<>();Set<String> seen=new HashSet<>(revisions.keySet());
        for(String name:paths){
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Синхронизация отменена");
            Path file=local.get(name);Base base=bases.get(name);List<Revision> hs=remoteHeads.getOrDefault(name,List.of());Set<String> hashes=new HashSet<>();for(var r:hs)hashes.add(r.hash());
            String current=null;
            if(file!=null)synchronized(gate){
                checkLocal(file);
                current=Disk.hash(file);
            }
            String cloud=hashes.size()==1?hashes.iterator().next():null;List<String> ids=hs.stream().map(Revision::id).sorted().toList();
            if(hashes.size()>1){conflicts.add(name);continue;}
            if(file==null){if(base!=null){missing++;if(!Objects.equals(base.hash(),cloud))conflicts.add(name);continue;}if(cloud!=null){receive(gate,hs.getFirst(),SyncPaths.resolve(root,name),null,entries,history);down++;bases.put(name,new Base(cloud,ids));}}
            else if(Objects.equals(current,cloud)){
                // Persist metadata-only changes once at the end, not the whole index per unchanged file.
                bases.put(name,new Base(current,ids));
                continue;
            }
            else if(cloud==null||base!=null&&Objects.equals(base.hash(),cloud)){
                synchronized(gate){checkLocal(file);if(!history.save(file,"Синхронизированная версия").hash().equals(current))throw new IOException("Файл изменился: "+name);}
                Revision r=publish(gate,name,file,current,ids,entries);seen.add(r.id());bases.put(name,new Base(current,List.of(r.id())));up++;
            }else if(base!=null&&Objects.equals(current,base.hash())){
                receive(gate,hs.getFirst(),file,current,entries,history);down++;bases.put(name,new Base(cloud,ids));
            }else{
                // Preserve both sides, including the unsent local edit, without choosing a winner.
                synchronized(gate){checkLocal(file);if(!history.save(file,"Локальная версия при конфликте").hash().equals(current))throw new IOException("Файл изменился: "+name);}
                Revision r=publish(gate,name,file,current,base==null?List.of():base.ids(),entries);seen.add(r.id());bases.put(name,new Base(current,List.of(r.id())));up++;conflicts.add(name);
            }
            write(stateFile,new State(bases,seen));
        }
        if(!bases.equals(before.files())||!seen.equals(before.seen()))write(stateFile,new State(bases,seen));
        return new Result(up,down,List.copyOf(conflicts),missing);
    }
}
