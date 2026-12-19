package workspace;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.file.*;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class CloudAcademySessionTest {
    @TempDir Path temp;
    private static class Remote implements CloudAcademySession.Storage {
        byte[] bytes;
        int writes;
        public byte[] read(){return bytes==null?null:bytes.clone();}
        public void write(byte[] value){bytes=value.clone();writes++;}
        public void delete(){bytes=null;}
    }
    @Test void sameCloudProfileCanReadSessionOnAnotherComputerWithoutDeviceKey()throws Exception{
        for(var provider:CloudOAuth.Provider.values()){
            Path a=temp.resolve(provider+"-PC1"),b=temp.resolve(provider+"-PC2");
            new WorkspaceStore(a);new WorkspaceStore(b);
            var profile=OrbitaProfile.open(a).bind(provider,"account","Student");
            profile.save(a);profile.save(b);
            Files.writeString(a.resolve(".journal/academy-account"),Disk.key("student"));
            Remote remote=new Remote();
            CloudAcademySession.save(remote,profile,a,"fixture-session");
            var saved=CloudAcademySession.read(remote,profile,b);
            assertEquals("fixture-session",saved.token());
            assertFalse(saved.toString().contains("fixture-session"));
            assertFalse(new String(remote.bytes).contains("password"));
            assertFalse(CloudAcademyCredentials.hasDeviceKey(b));
            assertFalse(AcademySessionStore.available(b));
            assertThrows(IOException.class,()->CloudAcademySession.restoreWith(remote,profile,b,true,t->{throw new IOException("expired");}));
            assertFalse(Files.exists(b.resolve(".journal/academy-account")));
            assertEquals("restored",CloudAcademySession.restoreWith(remote,profile,b,true,t->{
                assertEquals("fixture-session",t);return "restored";
            }));
            assertEquals(Disk.key("student"),Files.readString(b.resolve(".journal/academy-account")));
            assertFalse(Files.exists(AcademySessionStore.file(b)));
            CloudAcademySession.save(remote,profile,a,"fixture-session");
            assertEquals(1,remote.writes);
        }
    }
    @Test void renewableCredentialsWorkOnBothCloudsAndLoginOnlyOnAuthenticationFailure()throws Exception{
        for(var provider:CloudOAuth.Provider.values()){
            Path a=temp.resolve(provider+"-first"),b=temp.resolve(provider+"-second");
            new WorkspaceStore(a);new WorkspaceStore(b);
            var profile=OrbitaProfile.open(a).bind(provider,"account","Student");
            profile.save(a);profile.save(b);
            Files.writeString(a.resolve(".journal/academy-account"),Disk.key("student"));
            Remote remote=new Remote();
            CloudAcademySession.save(remote,profile,a,"old-token","student","fixture-password");
            var saved=CloudAcademySession.read(remote,profile,b);
            assertTrue(saved.renewable());assertFalse(saved.toString().contains("fixture-password"));
            assertEquals("valid",CloudAcademySession.resolve(saved,t->"valid",(u,p)->{fail("unnecessary login");return "";}));
            assertEquals("new-token",CloudAcademySession.resolve(saved,t->{throw new ru.javajournal.core.api.TopAcademySource.AuthException("expired");},(u,p)->{
                assertEquals("student",u);assertEquals("fixture-password",p);return "new-token";
            }));
            assertThrows(IOException.class,()->CloudAcademySession.resolve(saved,t->{throw new IOException("offline");},(u,p)->{fail("network error is not an expired session");return "";}));
            CloudAcademySession.refresh(remote,profile,a,"new-token");
            var renewed=CloudAcademySession.read(remote,profile,b);
            assertEquals("new-token",renewed.token());assertEquals("fixture-password",renewed.password());
            assertFalse(AcademySessionStore.available(b));
            remote.delete();CloudAcademySession.refresh(remote,profile,a,"not-recreated");
            assertNull(remote.bytes);
        }
    }
    @Test void upgradesLegacyTokenOnlyRecordAndChecksLoginBinding()throws Exception{
        Path root=temp.resolve("upgrade");new WorkspaceStore(root);
        var profile=OrbitaProfile.open(root).bind(CloudOAuth.Provider.GOOGLE,"id","Student");
        Files.writeString(root.resolve(".journal/academy-account"),Disk.key("student"));
        Remote remote=new Remote();
        CloudAcademySession.save(remote,profile,root,"old");
        assertThrows(ru.javajournal.core.api.TopAcademySource.AuthException.class,()->CloudAcademySession.resolve(CloudAcademySession.read(remote,profile,root),t->{throw new ru.javajournal.core.api.TopAcademySource.AuthException("expired");},(u,p)->{fail("no legacy password");return "";}));
        assertThrows(IOException.class,()->CloudAcademySession.save(remote,profile,root,"new","other","wrong"));
        CloudAcademySession.save(remote,profile,root,"new","student","fixture-password");
        assertTrue(CloudAcademySession.read(remote,profile,root).renewable());
    }
    @Test void deniesForeignAccountAndDifferentAcademyBinding()throws Exception{
        Path root=temp.resolve("profile");new WorkspaceStore(root);
        var profile=OrbitaProfile.open(root).bind(CloudOAuth.Provider.GOOGLE,"account","Student");
        Path binding=root.resolve(".journal/academy-account");Files.writeString(binding,Disk.key("student"));
        Remote remote=new Remote();CloudAcademySession.save(remote,profile,root,"fixture-session");
        var other=new OrbitaProfile(profile.id(),"","","", "GOOGLE","other",java.util.Map.of());
        assertThrows(IOException.class,()->CloudAcademySession.read(remote,other,root));
        Files.writeString(binding,Disk.key("other-student"));
        assertThrows(IOException.class,()->CloudAcademySession.save(remote,profile,root,"other-session"));
        assertEquals(1,remote.writes);
        assertFalse(SyncPaths.allowed("folder/"+CloudAcademySession.NAME));
    }
}
