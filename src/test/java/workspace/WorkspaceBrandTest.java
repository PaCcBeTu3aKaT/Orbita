package workspace;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import static org.junit.jupiter.api.Assertions.*;
class WorkspaceBrandTest {
 @TempDir Path home;
 @Test void developmentBuildAcceptsItsFinalReleaseButNoDowngrade(){
     assertTrue(WorkspaceBrand.BUILD.matches("[0-9]+[.][0-9]+[.][0-9]+(-dev)?"));
     assertTrue(ReleasePackages.newer("0.8.0","0.8.0-dev"));
     assertFalse(ReleasePackages.newer("0.8.0","0.8.0"));
     assertFalse(ReleasePackages.newer("0.7.9","0.8.0-dev"));
     assertTrue(ReleasePackages.newer("0.8.1","0.8.0-dev"));
     assertThrows(IllegalArgumentException.class,()->ReleasePackages.newer("0.9.0-dev","0.8.0-dev"));
 }
 @Test void stableBuildsStayOffPreviewChannel(){
     assertEquals("preview",ReleaseUpdateCheck.channelFor("0.9.0-dev"));
     assertEquals("stable",ReleaseUpdateCheck.channelFor("0.9.0"));
     assertTrue(ReleasePackages.newer("0.9.0","0.9.0-dev"));
     assertFalse(ReleasePackages.newer("0.8.9","0.9.0-dev"));
 }
 @Test void newProfilesUseNewName(){assertEquals(home.resolve("Орбита Demo"), WorkspaceBrand.defaultRoot(home,true));assertEquals(home.resolve("Орбита"),WorkspaceBrand.defaultRoot(home,false));}
 @Test void existingProfileIsNeverMovedOrMerged() throws Exception {Path old=Files.createDirectory(home.resolve("Journal Workspace Demo"));Files.writeString(old.resolve("notes.txt"),"keep");Files.createDirectory(home.resolve("Personal Workspace Demo"));assertEquals(old,WorkspaceBrand.defaultRoot(home,true));assertEquals("keep",Files.readString(old.resolve("notes.txt")));}
 @Test void previousPersonalWorkspaceIsRetained()throws Exception {Path old=Files.createDirectory(home.resolve("Personal Workspace"));assertEquals(old,WorkspaceBrand.defaultRoot(home,false));}
}
