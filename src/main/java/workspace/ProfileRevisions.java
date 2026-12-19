package workspace;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;

/** Append-only, verified system snapshots. Concurrent branches are retained, never silently overwritten. */
final class ProfileRevisions {
    private static final String UUID_TEXT="[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";
    private static final Pattern NAME=Pattern.compile("profile-("+UUID_TEXT+")_("+UUID_TEXT+")_(root|"+UUID_TEXT+")_([0-9a-f]{64})\\.zip");
    record Revision(String profile,String id,String parent,String hash,FileProvider.Entry entry){
        @Override public String toString(){return entry.modified()+" / "+id.substring(0,8);}
    }
    interface Storage {
        List<FileProvider.Entry> entries()throws IOException;
        void upload(Path file,String name)throws IOException;
        void download(FileProvider.Entry e,Path file)throws IOException;
    }
    static Storage cloud(CloudDrive drive,String system){return new Storage(){
        public List<FileProvider.Entry> entries()throws IOException{return drive.children(system);}
        public void upload(Path file,String name)throws IOException{drive.uploadSystem(file,system,name);}
        public void download(FileProvider.Entry e,Path file)throws IOException{drive.downloadEntry(e,file);}
    };}
    static List<Revision> revisions(Storage remote)throws IOException{
        Map<String,Revision> ids=new HashMap<>();Set<String> profiles=new HashSet<>();
        for(var e:remote.entries()){
            if(!e.name().startsWith("profile-"))continue;
            Matcher m=NAME.matcher(e.name());if(!m.matches()||e.folder())throw new IOException("Некорректная ревизия профиля; синхронизация остановлена");
            Revision revision=new Revision(m.group(1),m.group(2),m.group(3),m.group(4),e);
            if(ids.putIfAbsent(revision.id(),revision)!=null)throw new IOException("Дубликат ревизии профиля");profiles.add(revision.profile());
        }
        if(profiles.size()>1)throw new IOException("В системной папке несколько профилей. Автоматическое объединение запрещено.");
        Set<String> verified=new HashSet<>();for(var revision:ids.values()){
            Set<String> chain=new HashSet<>();Revision cursor=revision;
            while(!verified.contains(cursor.id())){if(!chain.add(cursor.id()))throw new IOException("Цикл ревизий");if(cursor.parent().equals("root"))break;cursor=ids.get(cursor.parent());if(cursor==null)throw new IOException("Отсутствует родительская ревизия. Восстановите папку из корзины.");}verified.addAll(chain);
        }
        return List.copyOf(ids.values());
    }
    static List<Revision> heads(List<Revision> revisions){Set<String> parents=new HashSet<>();for(var r:revisions)parents.add(r.parent());return revisions.stream().filter(r->!parents.contains(r.id())).sorted(Comparator.comparing(Revision::id)).toList();}
    static Optional<Revision> head(Storage remote)throws IOException{var heads=heads(revisions(remote));if(heads.size()>1)throw new IOException("Конфликт облачных ревизий. Обе версии сохранены, автоматическая перезапись запрещена.");return heads.stream().findFirst();}
    private static Path marker(Path root){return root.resolve(".journal/cloud-profile-revision");}
    static String base(Path root)throws IOException{Path file=marker(root);if(!Files.exists(file,LinkOption.NOFOLLOW_LINKS))return "root";if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)||Files.size(file)>80)throw new IOException("Недоступна локальная ревизия");String id=Files.readString(file).strip();if(!id.matches(UUID_TEXT))throw new IOException("Некорректная локальная ревизия");return id;}
    private static void setBase(Path root,String value)throws IOException{Path dest=marker(root);Path tmp=Files.createTempFile(dest.getParent(),"revision-",".part");try{Files.writeString(tmp,value);try{Files.move(tmp,dest,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}catch(AtomicMoveNotSupportedException e){Files.move(tmp,dest,StandardCopyOption.REPLACE_EXISTING);}}finally{Files.deleteIfExists(tmp);}}
    /** Initial backup only; existing cloud revisions are never replaced during login. */
    static boolean seed(Storage remote,Path root,WorkspaceArchive archive,OrbitaProfile profile)throws Exception{
        if(head(remote).isPresent()||!base(root).equals("root"))return false;
        publish(remote,root,archive,profile);
        return true;
    }
    static Revision publish(Storage remote,Path root,WorkspaceArchive archive,OrbitaProfile profile)throws Exception{
        String base=base(root);Optional<Revision> head=head(remote);
        if(head.isPresent()&&!head.get().profile().equals(profile.id()))throw new IOException("На диске уже существует другой профиль Орбиты");
        if(!head.map(Revision::id).orElse("root").equals(base))throw new IOException("Облачный профиль изменился. Локальные данные сохранены. Сначала восстановите актуальную версию отдельно.");
        Path dir=Files.createTempDirectory("orbita-profile-sync-");try{
            Path file=dir.resolve("profile.zip");archive.create(file,root,false);if(!archive.verify(file))throw new IOException("Архив профиля не подтверждён");
            String hash=Disk.hash(file),id=UUID.randomUUID().toString();String name="profile-"+profile.id()+"_"+id+"_"+base+"_"+hash+".zip";
            // Recheck before writing. Simultaneous writers still create separate detectable branches.
            if(!head(remote).map(Revision::id).orElse("root").equals(base))throw new IOException("Облачная ревизия изменилась во время подготовки");
            remote.upload(file,name);var after=head(remote).orElseThrow(()->new IOException("Не подтверждена облачная ревизия"));if(!after.id().equals(id))throw new IOException("Конфликт облачной ревизии");
            setBase(root,id);return after;
        }finally{PreviewProcess.removeTree(dir);}
    }
    static OrbitaProfile restore(Storage remote,Revision revision,Path target,WorkspaceArchive archive,CloudOAuth.Provider provider,String identity)throws Exception{
        if(Files.exists(target,LinkOption.NOFOLLOW_LINKS))throw new FileAlreadyExistsException(target.toString());
        Path scratch=Files.createTempDirectory(target.getParent(),"orbita-profile-restore-");try{
            Path file=scratch.resolve("profile.zip"),staged=scratch.resolve("profile");remote.download(revision.entry(),file);
            if(!Disk.hash(file).equals(revision.hash())||!archive.verify(file))throw new IOException("Контрольная сумма облачной ревизии не совпадает");
            archive.restoreWorkspace(file,staged,true,false);
            if(!Files.isRegularFile(OrbitaProfile.file(staged),LinkOption.NOFOLLOW_LINKS))throw new IOException("В копии нет профиля");
            OrbitaProfile profile=OrbitaProfile.open(staged);
            if(!profile.id().equals(revision.profile())||!profile.primaryProvider().equals(provider.name())||!profile.primaryId().equals(identity))throw new IOException("Копия не принадлежит подтверждённому основному аккаунту");
            // Account links are descriptive metadata only. Never register additional identities automatically.
            archive.restoreAssets(file);setBase(staged,revision.id());Files.move(staged,target);return profile;
        }finally{PreviewProcess.removeTree(scratch);}
    }
}
