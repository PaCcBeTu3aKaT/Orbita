package workspace;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ru.javajournal.core.model.*;
import java.nio.file.*;
import java.io.IOException;
import java.util.*;
import java.util.prefs.Preferences;
import java.util.zip.ZipFile;
import static org.junit.jupiter.api.Assertions.*;

class RefinementEightContinuationTest {
    @TempDir Path temp;
    private static Homework task(){return new Homework("42","Python","Урок №29 Модули","",null,"",HomeworkStatus.pending,null,"");}
    @Test void templatesPreserveExtensionAndNumber(){
        assertEquals("ДЗ 29.zip",AssignmentNames.name(task(),AssignmentNames.Template.SHORT,"Иванов",".zip"));
        assertEquals("python_hw_29.py",AssignmentNames.name(task(),AssignmentNames.Template.LATIN,"",".py"));
        assertEquals("Python - Урок №29 Модули.docx",AssignmentNames.name(task(),AssignmentNames.Template.SUBJECT,"",".docx"));
        assertThrows(IllegalArgumentException.class,()->AssignmentNames.name(task(),AssignmentNames.Template.TITLE,"","/bad"));
    }
    @Test void colorPreferenceAndContrast()throws Exception{
        Preferences prefs=Preferences.userRoot().node("test-orbita-"+UUID.randomUUID());try{String auto=SubjectColors.raw(prefs,"Python");assertEquals(auto,SubjectColors.automatic("Python"));SubjectColors.set(prefs,"Python","#ffffff");assertEquals("#ffffff",SubjectColors.raw(prefs,"Python"));assertTrue(Theme.contrast(SubjectColors.readable("#ffffff",Theme.LIGHT.surface(),Theme.LIGHT.text()),Theme.LIGHT.surface())>=4.5);assertTrue(ProfilePreferences.snapshot(prefs).stringPropertyNames().stream().anyMatch(x->x.startsWith("root/subject.color.")));SubjectColors.set(prefs,"Python",null);assertEquals(auto,SubjectColors.raw(prefs,"Python"));}finally{prefs.removeNode();}
    }
    @Test void submissionArchiveOmitsSecretsAndBuildButPreservesSources()throws Exception{
        Path root=temp.resolve("root");new WorkspaceStore(root);Path project=Files.createDirectory(root.resolve("project"));Files.writeString(project.resolve("main.py"),"print(1)");Files.writeString(project.resolve("token.json"),"secret-test");Files.createDirectories(project.resolve("build"));Files.writeString(project.resolve("build/out.txt"),"generated");Files.createDirectories(project.resolve("assets"));Files.writeString(project.resolve("assets/data.txt"),"data");Path output=SafeArchive.pack(root,root,List.of(project),"ДЗ 29.zip",true);try(ZipFile zip=new ZipFile(output.toFile())){assertNotNull(zip.getEntry("project/main.py"));assertNotNull(zip.getEntry("project/assets/data.txt"));assertNull(zip.getEntry("project/token.json"));assertNull(zip.getEntry("project/build/out.txt"));}assertTrue(Files.exists(project.resolve("token.json")));assertNotEquals(output,SafeArchive.pack(root,root,List.of(project),"ДЗ 29.zip",true));
    }
    private static final class FakeRemote implements ProfileRevisions.Storage {
        final Map<String,byte[]> files=new LinkedHashMap<>();
        public List<FileProvider.Entry> entries(){return files.entrySet().stream().map(e->new FileProvider.Entry(e.getKey(),e.getKey(),false,e.getValue().length,"2026-12-16","",true)).toList();}
        public void upload(Path file,String name)throws IOException{if(files.putIfAbsent(name,Files.readAllBytes(file))!=null)throw new IOException("Already exists");}
        public void download(FileProvider.Entry e,Path file)throws IOException{Files.write(file,files.get(e.name()),StandardOpenOption.CREATE_NEW);}
    }
    @Test void revisionRoundTripRejectsStaleAndForeignProfile()throws Exception{
        Path root=temp.resolve("root"),home=Files.createDirectory(temp.resolve("home"));new WorkspaceStore(root);var profile=OrbitaProfile.open(root).bind(CloudOAuth.Provider.GOOGLE,"owner-id","Student");profile.save(root);Files.writeString(root.resolve(".journal/academy-account"),Disk.key("student"));Files.writeString(root.resolve(".journal/academy-session.dpapi"),"not exported");Files.writeString(root.resolve("work.txt"),"not exported");
        Preferences prefs=Preferences.userRoot().node("test-orbita-"+UUID.randomUUID());try{WorkspaceArchive archive=new WorkspaceArchive(prefs,home);FakeRemote remote=new FakeRemote();assertTrue(ProfileRevisions.seed(remote,root,archive,profile));assertFalse(ProfileRevisions.seed(remote,root,archive,profile));var first=ProfileRevisions.head(remote).orElseThrow();assertEquals(first.id(),ProfileRevisions.base(root));Path restored=temp.resolve("restored");assertEquals(profile.id(),ProfileRevisions.restore(remote,first,restored,archive,CloudOAuth.Provider.GOOGLE,"owner-id").id());assertFalse(Files.exists(restored.resolve("work.txt")));assertFalse(Files.exists(restored.resolve(".journal/academy-session.dpapi")));assertThrows(IOException.class,()->ProfileRevisions.restore(remote,first,temp.resolve("wrong"),archive,CloudOAuth.Provider.GOOGLE,"other-id"));assertFalse(Files.exists(temp.resolve("wrong")));var next=ProfileRevisions.publish(remote,root,archive,profile);assertEquals(first.id(),next.parent());assertThrows(IOException.class,()->ProfileRevisions.publish(remote,restored,archive,profile));assertEquals(2,remote.files.size());
            String branchName=next.entry().name().replace(next.id(),UUID.randomUUID().toString());remote.files.put(branchName,remote.files.get(next.entry().name()));assertThrows(IOException.class,()->ProfileRevisions.head(remote));assertEquals(2,ProfileRevisions.heads(ProfileRevisions.revisions(remote)).size());
        }finally{prefs.removeNode();}
    }
    @Test void automaticLoginDoesNotReplaceExistingOrUnreadableCloudData()throws Exception{
        Path root=temp.resolve("root");new WorkspaceStore(root);
        var profile=OrbitaProfile.open(root).bind(CloudOAuth.Provider.GOOGLE,"id","Student");
        class Remote implements CloudAcademyCredentials.Storage{
            boolean broken;
            public byte[] read()throws IOException{if(broken)throw new IOException();return new byte[]{1};}
            public void write(byte[] bytes){fail("existing data overwritten");}
            public void delete(){fail("existing data removed");}
        }
        var remote=new Remote();
        assertEquals(CloudAcademyCredentials.Enrollment.EXISTS,CloudAcademyCredentials.enrollIfAbsent(remote,profile,root,"student","test"));
        remote.broken=true;
        assertEquals(CloudAcademyCredentials.Enrollment.UNAVAILABLE,CloudAcademyCredentials.enrollIfAbsent(remote,profile,root,"student","test"));
        assertFalse(CloudAcademyCredentials.hasDeviceKey(root));
        assertFalse(new LoginView.Credentials("student","test-password",false,true,true).toString().contains("test-password"));
    }
    @Test void guestRemovalRejectsPersistentProfilesAndDoesNotFollowLinks()throws Exception{
        Path base=temp.toAbsolutePath(),permanent=base.resolve("abcdef123456");
        new WorkspaceStore(permanent);
        Path marker=Files.writeString(permanent.resolve("keep.txt"),"keep");
        assertThrows(IOException.class,()->ProfileCleanup.removeGuest(base,permanent));
        Path guest=Files.createTempDirectory(Files.createDirectory(base.resolve("Temporary")),"session-");
        new WorkspaceStore(guest);
        try{Files.createSymbolicLink(guest.resolve("alias"),permanent);}catch(UnsupportedOperationException|IOException ignored){}
        ProfileCleanup.removeGuest(base,guest);
        assertFalse(Files.exists(guest));assertTrue(Files.exists(marker));
    }
    @Test void cloudCredentialConsentPayloadRejectsWrongIdentity()throws Exception{
        Path root=temp.resolve("root");new WorkspaceStore(root);var p=OrbitaProfile.open(root).bind(CloudOAuth.Provider.GOOGLE,"owner-id","Student");Files.writeString(root.resolve(".journal/academy-account"),Disk.key("student"));
        class Remote implements CloudAcademyCredentials.Storage {byte[] value;public byte[] read(){return value==null?null:value.clone();}public void write(byte[] bytes){value=bytes.clone();}public void delete(){value=null;}}
        Remote remote=new Remote();char[] phrase="test fixture passphrase".toCharArray();
        CloudAcademyCredentials.save(remote,p,root,"student","test-only",phrase);
        assertFalse(new String(remote.read(),java.nio.charset.StandardCharsets.UTF_8).contains("test-only"));
        var value=CloudAcademyCredentials.readSaved(remote,p,root,phrase);
        assertEquals("test-only",value.password());assertFalse(value.toString().contains("test-only"));CloudAcademyCredentials.validate(value,p,root);
        var other=p.bind(CloudOAuth.Provider.YANDEX,"other","Other").primary(CloudOAuth.Provider.YANDEX,"other");
        assertThrows(IOException.class,()->CloudAcademyCredentials.validate(value,other,root));
        assertThrows(IOException.class,()->CloudAcademyCredentials.readSaved(remote,other,root,phrase));
        assertThrows(IOException.class,()->CloudAcademyCredentials.readSaved(remote,p,root,"incorrect passphrase".toCharArray()));
        assertThrows(IOException.class,()->CloudAcademyCredentials.save(remote,p,root,"different","test-only",phrase));
        var envelope=CloudOAuth.JSON.readValue(remote.read(),CloudAcademyCredentials.Envelope.class);
        envelope.ciphertext()[0]^=1;remote.write(CloudOAuth.JSON.writeValueAsBytes(envelope));
        assertThrows(IOException.class,()->CloudAcademyCredentials.readSaved(remote,p,root,phrase));
        remote.write(CloudOAuth.JSON.writeValueAsBytes(value));
        assertThrows(IOException.class,()->CloudAcademyCredentials.readSaved(remote,p,root,phrase));
        remote.delete();assertNull(remote.read());Arrays.fill(phrase,'\0');
    }
}
