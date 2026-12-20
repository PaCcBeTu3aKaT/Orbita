package workspace;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class WorkSyncTest {
    @TempDir Path temp;
    static final class Remote implements ProfileRevisions.Storage {
        final Path folder; int uploads,downloads;
        Remote(Path folder)throws IOException{this.folder=Files.createDirectories(folder);}
        public List<FileProvider.Entry> entries()throws IOException{try(var files=Files.list(folder)){var result=new ArrayList<FileProvider.Entry>();for(Path p:files.toList())result.add(new FileProvider.Entry(p.toString(),p.getFileName().toString(),false,Files.size(p),"","",false));return result;}}
        public void upload(Path file,String name)throws IOException{Files.copy(file,folder.resolve(name));uploads++;}
        public void download(FileProvider.Entry e,Path file)throws IOException{Files.copy(Path.of(e.id()),file);downloads++;}
    }
    Path device(String name)throws IOException{return Files.createDirectory(temp.resolve(name));}
    WorkSync sync(Path root,Remote remote)throws IOException{return new WorkSync(root,"same-account",remote);}
    @Test void networkDoesNotHoldWorkspaceLockAndLocalEditWinsDuringDownload()throws Exception{
        Object gate=new Object();
        Path pc=device("first"),other=device("other"),target=other.resolve("a.txt");
        Remote remote=new Remote(temp.resolve("cloud"));
        ProfileRevisions.Storage checked=new ProfileRevisions.Storage(){
            public List<FileProvider.Entry> entries()throws IOException{
                assertFalse(Thread.holdsLock(gate));return remote.entries();
            }
            public void upload(Path file,String name)throws IOException{
                assertFalse(Thread.holdsLock(gate));remote.upload(file,name);
            }
            public void download(FileProvider.Entry e,Path file)throws IOException{
                assertFalse(Thread.holdsLock(gate));remote.download(e,file);
                if(e.name().startsWith("b-"))Files.writeString(target,"local edit");
            }
        };
        Files.writeString(pc.resolve("a.txt"),"remote");
        var sender=new WorkSync(pc,"test",checked);
        sender.sync(gate);
        Path index;
        try(var files=Files.walk(pc)){index=files.filter(f->f.endsWith("state.json")).findFirst().orElseThrow();}
        var marker=Files.setLastModifiedTime(index,java.nio.file.attribute.FileTime.fromMillis(100000)).toFile().lastModified();
        sender.sync(gate);
        assertEquals(marker,index.toFile().lastModified());
        var receiver=new WorkSync(other,"test",checked);
        assertThrows(FileAlreadyExistsException.class,()->receiver.sync(gate));
        assertEquals("local edit",Files.readString(target));
    }
    @Test void twoDevicesAndDeduplication()throws Exception{
        Path pc=device("pc"),mac=device("mac");Remote remote=new Remote(temp.resolve("cloud"));Path first=pc.resolve("Учебная работа.pptx"),second=mac.resolve(first.getFileName());
        Files.writeString(first,"one");assertEquals(1,sync(pc,remote).sync().uploaded());assertEquals(2,remote.uploads);
        assertEquals(1,sync(mac,remote).sync().downloaded());assertEquals("one",Files.readString(second));
        Files.writeString(second,"two");assertEquals(1,sync(mac,remote).sync().uploaded());assertEquals(1,sync(pc,remote).sync().downloaded());assertEquals("two",Files.readString(first));
        int uploads=remote.uploads;int downloads=remote.downloads;assertEquals(0,sync(pc,remote).sync().uploaded());assertEquals(0,sync(mac,remote).sync().downloaded());assertEquals(uploads,remote.uploads);assertEquals(downloads,remote.downloads);
        var versions=new VersionStore(pc).list(first);assertTrue(versions.size()>=2);assertEquals(Disk.key("two"),versions.getFirst().hash());
    }
    @Test void simultaneousEditsRemainIndependent()throws Exception{
        Path pc=device("pc"),mac=device("mac");Remote remote=new Remote(temp.resolve("cloud"));Path a=pc.resolve("work.txt"),b=mac.resolve("work.txt");Files.writeString(a,"base");sync(pc,remote).sync();sync(mac,remote).sync();Files.writeString(a,"PC edit");Files.writeString(b,"Mac edit");sync(pc,remote).sync();assertEquals(List.of("work.txt"),sync(mac,remote).sync().conflicts());assertEquals(List.of("work.txt"),sync(pc,remote).sync().conflicts());assertEquals("PC edit",Files.readString(a));assertEquals("Mac edit",Files.readString(b));assertTrue(Files.exists(remote.folder.resolve("b-"+Disk.key("Mac edit"))));assertTrue(Files.exists(remote.folder.resolve("b-"+Disk.key("PC edit"))));
    }
    @Test void explicitConflictResolutionRetainsBothVersions()throws Exception{
        Path pc=device("pc"),mac=device("mac");Remote remote=new Remote(temp.resolve("cloud"));Path a=pc.resolve("work.txt"),b=mac.resolve("work.txt");Files.writeString(a,"base");sync(pc,remote).sync();sync(mac,remote).sync();Files.writeString(a,"one");Files.writeString(b,"two");sync(pc,remote).sync();sync(mac,remote).sync();var versionList=sync(pc,remote).versions();var conflicts=versionList.stream().filter(WorkSync.CloudVersion::conflict).toList();assertEquals(2,conflicts.size());var old=conflicts.stream().filter(v->v.revision().hash().equals(Disk.key("two"))).findFirst().orElseThrow();Path export=temp.resolve("export.txt");sync(pc,remote).export(old.revision(),export);assertEquals("two",Files.readString(export));Set<String> ids=new HashSet<>();conflicts.forEach(v->ids.add(v.revision().id()));sync(pc,remote).acceptLocal("work.txt",ids);assertEquals(4,sync(pc,remote).versions().size());assertEquals(1,sync(mac,remote).sync().downloaded());assertEquals("one",Files.readString(b));assertTrue(sync(pc,remote).sync().conflicts().isEmpty());
    }
    @Test void normalizedUnicodeAcrossDevices()throws Exception{
        Path pc=device("pc"),mac=device("mac");Remote remote=new Remote(temp.resolve("cloud"));Path a=pc.resolve("caf\u00e9.txt"),b=mac.resolve("cafe\u0301.txt");Files.writeString(a,"one");Files.writeString(b,"one");sync(pc,remote).sync();assertEquals(0,sync(mac,remote).sync().uploaded());Files.writeString(a,"two");sync(pc,remote).sync();assertEquals(1,sync(mac,remote).sync().downloaded());assertEquals("two",Files.readString(b));assertFalse(Files.exists(mac.resolve("caf\u00e9.txt")));
    }
    @Test void noDeletionPropagationAndMissingRemoteStops()throws Exception{
        Path pc=device("pc"),mac=device("mac");Remote remote=new Remote(temp.resolve("cloud"));Path a=pc.resolve("work.txt"),b=mac.resolve("work.txt");Files.writeString(a,"base");sync(pc,remote).sync();sync(mac,remote).sync();Files.delete(a);assertEquals(1,sync(pc,remote).sync().missing());assertFalse(Files.exists(a));sync(mac,remote).sync();assertEquals("base",Files.readString(b));try(var files=Files.list(remote.folder)){Files.delete(files.filter(p->p.getFileName().toString().startsWith("r-")).findFirst().orElseThrow());}assertThrows(IOException.class,()->sync(mac,remote).sync());assertEquals("base",Files.readString(b));
    }
    @Test void excludesSecretsGitAndTemporaryFiles()throws Exception{
        Path pc=device("pc");Remote remote=new Remote(temp.resolve("cloud"));Files.writeString(pc.resolve(".env"),"secret");Files.writeString(pc.resolve("client_secret_example.json"),"secret");Files.writeString(pc.resolve("~$doc.docx"),"temporary");Files.writeString(pc.resolve("public.txt"),"ok");Path git=Files.createDirectory(pc.resolve("project"));Files.createDirectory(git.resolve(".git"));Files.writeString(git.resolve("file.java"),"code");assertEquals(1,sync(pc,remote).sync().uploaded());assertEquals(2,remote.uploads);
    }
    @Test void corruptObjectNotInstalled()throws Exception{
        Path pc=device("pc"),mac=device("mac");Remote remote=new Remote(temp.resolve("cloud"));Files.writeString(pc.resolve("work.txt"),"abc");sync(pc,remote).sync();Files.writeString(remote.folder.resolve("b-"+Disk.key("abc")),"xyz");assertThrows(IOException.class,()->sync(mac,remote).sync());assertFalse(Files.exists(mac.resolve("work.txt")));
    }
    @Test void rejectsCrossPlatformCaseCollisionAndTraversal()throws Exception{
        Path pc=device("pc"),mac=device("mac");Remote remote=new Remote(temp.resolve("cloud"));Files.writeString(pc.resolve("WORK.txt"),"one");sync(pc,remote).sync();Files.writeString(mac.resolve("work.txt"),"two");assertThrows(IOException.class,()->sync(mac,remote).sync());assertEquals("two",Files.readString(mac.resolve("work.txt")));assertFalse(SyncPaths.allowed("../escape"));assertFalse(SyncPaths.allowed("CON.txt"));assertFalse(SyncPaths.allowed("a\\b"));assertFalse(SyncPaths.allowed("a:stream"));
    }
}
