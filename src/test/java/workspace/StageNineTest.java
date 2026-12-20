package workspace;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.zip.*;
import static org.junit.jupiter.api.Assertions.*;

class StageNineTest {
    @TempDir Path temp;
    private static final ObjectMapper JSON=new ObjectMapper();
    private static KeyPair key()throws Exception{return KeyPairGenerator.getInstance("Ed25519").generateKeyPair();}
    private Path bundle(KeyPair key,String id,String kind,String version,String channel,String platform,Map<String,byte[]> files,boolean tamper)throws Exception{
        Path payload=Files.createTempFile(temp,"payload-",".zip");
        try(var zip=new ZipOutputStream(Files.newOutputStream(payload))){
            for(var e:files.entrySet()){zip.putNextEntry(new ZipEntry(e.getKey()));zip.write(e.getValue());zip.closeEntry();}
        }
        var m=new ReleasePackages.Manifest(id,kind,version,channel,platform,"0.7.0","1.0.0",tamper?"0".repeat(64):Disk.hash(payload),List.of("Файлы"),List.of(),"Тестовый пакет",kind.equals("plugin")?"app.jar":null);
        byte[] manifest=JSON.writeValueAsBytes(m);
        Signature signature=Signature.getInstance("Ed25519");signature.initSign(key.getPrivate());signature.update(manifest);
        Path path=Files.createTempFile(temp,"bundle-",".zip");
        try(var zip=new ZipOutputStream(Files.newOutputStream(path))){
            for(var e:Map.of("manifest.json",manifest,"manifest.sig",signature.sign(),"payload.zip",Files.readAllBytes(payload)).entrySet()){
                zip.putNextEntry(new ZipEntry(e.getKey()));zip.write(e.getValue());zip.closeEntry();
            }
        }
        return path;
    }
    private Map<String,byte[]> files(){return Map.of("app.jar",new byte[]{1,2,3});}
    @Test void signedSlotsAndDuplicateProtection()throws Exception{
        var key=key();var store=new ReleasePackages(temp.resolve("store"));
        var b=bundle(key,"example","plugin","1.0.0","preview","any",files(),false);
        var slot=store.stage(b,key.getPublic(),"0.7.0","preview");
        assertArrayEquals(files().get("app.jar"),Files.readAllBytes(slot.path().resolve("content/app.jar")));
        assertThrows(IOException.class,()->store.stage(b,key.getPublic(),"0.7.0","preview"));
        var next=bundle(key,"example","plugin","1.1.0","preview","any",files(),false);
        store.stage(next,key.getPublic(),"0.7.0","preview");
        assertEquals(List.of("1.1.0","1.0.0"),store.list().stream().map(x->x.manifest().version()).toList());
        assertTrue(Files.exists(slot.path()));
    }
    @Test void wrongSignatureHashChannelAndPlatformNeverInstall()throws Exception{
        var key=key();var wrong=key();var store=new ReleasePackages(temp.resolve("store"));
        var b=bundle(key,"example","plugin","1.0.0","preview","any",files(),false);
        assertThrows(SignatureException.class,()->store.stage(b,wrong.getPublic(),"0.7.0","preview"));
        assertThrows(IOException.class,()->store.stage(b,key.getPublic(),"0.7.0","stable"));
        var invalid=bundle(key,"example","plugin","1.0.0","preview","any",files(),true);
        assertThrows(IOException.class,()->store.stage(invalid,key.getPublic(),"0.7.0","preview"));
        var platform=bundle(key,"example","plugin","1.0.0","preview","other-x64",files(),false);
        assertThrows(IOException.class,()->store.stage(platform,key.getPublic(),"0.7.0","preview"));
        assertTrue(store.list().isEmpty());
    }
    @Test void traversalCaseCollisionAndPublisherChangeAreRejected()throws Exception{
        var key=key();var store=new ReleasePackages(temp.resolve("store"));
        for(var bad:List.of(Map.of("../evil",new byte[]{1},"app.jar",new byte[]{2}),Map.of("App.jar",new byte[]{1},"app.jar",new byte[]{2}),Map.of("CON.txt",new byte[]{1},"app.jar",new byte[]{2}))){
            var b=bundle(key,"example","plugin","1.0.0","preview","any",bad,false);
            assertThrows(IOException.class,()->store.stage(b,key.getPublic(),"0.7.0","preview"));
        }
        assertFalse(Files.exists(temp.resolve("evil")));
        store.stage(bundle(key,"example","plugin","1.0.0","preview","any",files(),false),key.getPublic(),"0.7.0","preview");
        var other=key();
        assertThrows(IOException.class,()->store.stage(bundle(other,"example","plugin","1.1.0","preview","any",files(),false),other.getPublic(),"0.7.0","preview"));
        assertEquals(1,store.list().size());
    }
    @Test void updateOnlyStagesAndRejectsDowngrade()throws Exception{
        var key=key();var store=new ReleasePackages(temp.resolve("store"));Path active=Files.writeString(temp.resolve("active-app"),"old");
        var old=bundle(key,"orbita","update","0.7.0","preview",ReleasePackages.platform(),files(),false);
        assertThrows(IOException.class,()->store.stage(old,key.getPublic(),"0.7.0","preview"));
        var next=bundle(key,"orbita","update","0.8.0","preview",ReleasePackages.platform(),files(),false);
        var slot=store.stage(next,key.getPublic(),"0.7.0","preview");
        assertEquals("old",Files.readString(active));assertEquals("update",slot.manifest().kind());
        assertThrows(IOException.class,()->store.launch(slot,temp.resolve("data"),"0.7.0"));
    }
    @Test void versionPinPersistsAndSurvivesRenameWithoutChangingFile()throws Exception{
        Path root=Files.createDirectory(temp.resolve("workspace"));Path f=Files.writeString(root.resolve("doc.txt"),"original");
        var store=new VersionStore(root);var original=store.save(f,"first");assertFalse(original.pinned());
        var pinned=store.pin(f,original,true);assertTrue(pinned.pinned());
        assertEquals(pinned,new VersionStore(root).list(f).getFirst());
        Path moved=Files.move(f,root.resolve("renamed.txt"));store.moved(f,moved);
        assertTrue(store.list(moved).getFirst().pinned());assertEquals("original",Files.readString(moved));
        assertFalse(store.pin(moved,pinned,false).pinned());
    }
    @Test void zipComparisonRecognizesSameSizeChangedBytesAndMembership()throws Exception{
        Path root=Files.createDirectory(temp.resolve("zip-workspace"));Path f=root.resolve("document.zip");
        try(var out=new ZipOutputStream(Files.newOutputStream(f))){for(String name:List.of("same","changed","removed")){out.putNextEntry(new ZipEntry(name));out.write(1);out.closeEntry();}}
        var versions=new VersionStore(root);var a=versions.save(f,"first");
        try(var out=new ZipOutputStream(Files.newOutputStream(f))){for(String name:List.of("same","changed","added")){out.putNextEntry(new ZipEntry(name));out.write(name.equals("changed")?2:1);out.closeEntry();}}
        var b=versions.save(f,"second");String result=versions.compareText(f,a,b);
        assertTrue(result.contains("~ changed"));assertTrue(result.contains("- removed"));assertTrue(result.contains("+ added"));assertFalse(result.contains("~ same"));
    }
    @Test void actualSignedJavaPluginRunsOnlyOnExplicitLaunch()throws Exception{
        Path javaDir=Files.createDirectory(temp.resolve("source"));
        Path source=Files.writeString(javaDir.resolve("Probe.java"),"""
            public class Probe {
                public static void main(String[] args) throws Exception {
                    java.nio.file.Files.writeString(java.nio.file.Path.of(System.getenv("ORBITA_PLUGIN_DATA"),"result.txt"),"ok");
                }
            }
            """);
        assertEquals(0,javax.tools.ToolProvider.getSystemJavaCompiler().run(null,null,null,"-d",javaDir.toString(),source.toString()));
        Path jar=temp.resolve("app.jar");var manifest=new java.util.jar.Manifest();
        manifest.getMainAttributes().put(java.util.jar.Attributes.Name.MANIFEST_VERSION,"1.0");manifest.getMainAttributes().put(java.util.jar.Attributes.Name.MAIN_CLASS,"Probe");
        try(var out=new java.util.jar.JarOutputStream(Files.newOutputStream(jar),manifest)){out.putNextEntry(new java.util.jar.JarEntry("Probe.class"));Files.copy(javaDir.resolve("Probe.class"),out);out.closeEntry();}
        var key=key();var store=new ReleasePackages(temp.resolve("store"));Path data=temp.resolve("plugin-data");
        var slot=store.stage(bundle(key,"example","plugin","1.0.0","preview","any",Map.of("app.jar",Files.readAllBytes(jar)),false),key.getPublic(),"0.7.0","preview");
        assertFalse(Files.exists(data));
        // Altering the extracted copy must not affect the launched, independently verified payload.
        Files.writeString(slot.path().resolve("content/app.jar"),"modified");
        Process process=store.launch(slot,data,"0.7.0");
        try{assertTrue(process.waitFor(15,java.util.concurrent.TimeUnit.SECONDS));assertEquals(0,process.exitValue());}
        finally{if(process.isAlive())process.destroyForcibly();}
        assertEquals("ok",Files.readString(data.resolve("example/result.txt")));
        Files.writeString(slot.path().resolve("payload.zip"),"modified");
        assertThrows(IOException.class,()->store.launch(slot,data,"0.7.0"));
    }
    @Test void updateMetadataSelectsOnlyNewerMatchingPlatformAndChannel(){
        String platform=ReleasePackages.platform();
        var assets=List.of(
            new GitHubClient.Release("v0.7.0","", "",List.of(new GitHubClient.Asset(1,"orbita-0.7.0-"+platform+"-preview.zip",10))),
            new GitHubClient.Release("v0.8.0","", "",List.of(new GitHubClient.Asset(2,"orbita-0.8.0-"+platform+"-preview.zip",10))),
            new GitHubClient.Release("v0.9.0","", "",List.of(new GitHubClient.Asset(3,"orbita-0.9.0-"+platform+"-stable.zip",10))),
            new GitHubClient.Release("v1.0.0","", "",List.of(new GitHubClient.Asset(4,"orbita-1.0.0-other-x64-preview.zip",10))),
            new GitHubClient.Release("v1.1.0","", "",List.of(new GitHubClient.Asset(5,"orbita-1.1.0-"+platform+"-preview.zip",600L*1024*1024))));
        assertEquals("0.8.0",ReleaseUpdateCheck.find(assets,"0.7.0","preview",platform).orElseThrow().version());
        assertEquals("0.9.0",ReleaseUpdateCheck.find(assets,"0.7.0","stable",platform).orElseThrow().version());
        assertTrue(ReleaseUpdateCheck.find(assets,"0.9.0","preview",platform).isEmpty());
    }
    @Test void removalOfOnePackageLeavesOtherVersionsAndData()throws Exception{
        var key=key();var store=new ReleasePackages(temp.resolve("store"));
        var first=store.stage(bundle(key,"example","plugin","1.0.0","preview","any",files(),false),key.getPublic(),"0.7.0","preview");
        var second=store.stage(bundle(key,"example","plugin","1.1.0","preview","any",files(),false),key.getPublic(),"0.7.0","preview");
        var data=Files.writeString(temp.resolve("user-data"),"keep");
        store.remove(second);assertEquals(List.of(first),store.list());
        assertFalse(Files.exists(second.path()));assertEquals("keep",Files.readString(data));
    }

    @Test void cachedUpdateRequiresOriginalSignatureAndPayload()throws Exception{
        var pair=key();
        var store=new ReleasePackages(temp.resolve("store"));
        var archive=bundle(pair,"orbita","update","0.9.0","preview",ReleasePackages.platform(),files(),false);
        var key=pair.getPublic();
        assertFalse(store.hasVerifiedUpdate("0.9.0",key,"0.8.0-dev","preview"));
        var slot=store.stageUpdate(archive,key,"0.8.0-dev","preview","0.9.0");
        assertTrue(store.hasVerifiedUpdate("0.9.0",key,"0.8.0-dev","preview"));
        assertThrows(SignatureException.class,()->store.hasVerifiedUpdate("0.9.0",key().getPublic(),"0.8.0-dev","preview"));
        assertThrows(IOException.class,()->store.hasVerifiedUpdate("0.9.0",key,"0.8.0-dev","stable"));
        Path payload=slot.path().resolve("payload.zip");
        byte[] bytes=Files.readAllBytes(payload);
        bytes[0]^=1;
        Files.write(payload,bytes);
        assertThrows(IOException.class,()->store.hasVerifiedUpdate("0.9.0",key,"0.8.0-dev","preview"));
        bytes[0]^=1;
        Files.write(payload,bytes);
        Files.write(slot.path().resolve("manifest.sig"),new byte[64]);
        assertThrows(SignatureException.class,()->store.hasVerifiedUpdate("0.9.0",key,"0.8.0-dev","preview"));
    }

    @Test void unrelatedSignedBundlesNeverEnterUpdateStore()throws Exception{
        var pair=key();
        var store=new ReleasePackages(temp.resolve("store"));
        var plugin=bundle(pair,"example","plugin","0.9.0","preview","any",files(),false);
        var other=bundle(pair,"orbita","update","0.9.1","preview",ReleasePackages.platform(),files(),false);
        for(Path archive:List.of(plugin,other))
            assertThrows(IOException.class,()->store.stageUpdate(archive,pair.getPublic(),"0.8.0-dev","preview","0.9.0"));
        assertTrue(store.list().isEmpty());
    }

    @Test void pluginDoesNotInheritApplicationVariables(){
        var env=new HashMap<>(Map.of("Path","bin","Orbita_TOKEN","a","ORBITA_PLUGIN_DATA","b",
            "JW_HOME","c","GH_TOKEN","d","GITHUB_TOKEN","e","JAVA_TOOL_OPTIONS","f"));
        ReleasePackages.cleanPluginEnvironment(env);
        assertEquals(Map.of("Path","bin"),env);
    }
}
