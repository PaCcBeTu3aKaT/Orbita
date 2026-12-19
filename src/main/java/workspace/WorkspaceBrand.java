package workspace;

import java.nio.file.*;
import java.util.prefs.Preferences;
import javafx.scene.image.Image;
import javafx.stage.Stage;

/** Preserve the preference namespace, GitHub registration and legacy data paths. */
final class WorkspaceBrand {
    static final String NAME = "Орбита";
    static final String BUILD = build();
    static final String TITLE = NAME + " — " + BUILD.replace("-alpha-refinement-8-drive-fix"," Alpha · Google Диск").replace("-alpha-refinement-8-integration-login-selection-fix"," Alpha Refinement VIII Login & Selection Fix").replace("-alpha-refinement-8-integration-settings-fix"," Alpha Refinement VIII Integration Settings Fix").replace("-alpha-refinement-8-integration-preview"," Alpha Refinement VIII Integration Preview").replace("-alpha-refinement-8-stage-10-", " Alpha Refinement VIII Stage 10 ").replace("templates-preview","Templates Preview");
    private static String build(){var values=new java.util.Properties();try(var in=WorkspaceBrand.class.getResourceAsStream("build-info.properties")){if(in!=null){values.load(in);return values.getProperty("version","dev");}}catch(java.io.IOException ignored){}return "dev";}
    private WorkspaceBrand() {}
    static Path defaultRoot(Path home, boolean demo) {
        String suffix = demo ? " Demo" : "";
        Path legacy = home.resolve("Journal Workspace" + suffix);
        // Never rename, merge or move a user's existing workspace implicitly.
        Path previous=home.resolve("Personal Workspace"+suffix);
        return Files.exists(legacy,LinkOption.NOFOLLOW_LINKS)?legacy:Files.exists(previous,LinkOption.NOFOLLOW_LINKS)?previous:home.resolve(NAME+suffix);
    }
    static Path root(Preferences prefs, boolean demo) {
        return Path.of(prefs.get(demo ? "demoRoot" : "liveRoot",
                defaultRoot(Path.of(System.getProperty("user.home")), demo).toString()));
    }
    static void icon(Stage stage, boolean soviet) {
        String kind = "sovietwave";
        stage.getIcons().clear();
        for (int size : new int[]{16,24,32,48,64,128,256}) {
            var url = WorkspaceBrand.class.getResource("brand/" + kind + "-" + size + ".png");
            if (url != null) stage.getIcons().add(new Image(url.toExternalForm()));
        }
    }
}
