package workspace;
public final class Main {
    private Main() {}
    public static void main(String[] args) {
        if (args.length == 1 && "--check-package".equals(args[0])) {
            verifyPackage();
            return;
        }
        PerformanceMetrics.begin();
        GoogleDesktopRegistration.rememberPackaged();
        javafx.application.Application.launch(FxWorkspace.class,args);
    }

    // Run from the extracted archive before publication. No browser, profile or network.
    private static void verifyPackage() {
        System.setProperty("orbita.verifyPackage", "true");
        var registration = CloudOAuth.Config.packagedClients();
        for (String key : java.util.List.of("ORBITA_GOOGLE_CLIENT_ID", "ORBITA_GOOGLE_CLIENT_SECRET",
                                          "ORBITA_YANDEX_CLIENT_ID")) {
            if (registration.getProperty(key, "").isBlank()) throw new IllegalStateException("Missing " + key);
        }
        if (Runtime.version().feature() != 27 || !WorkspaceBrand.BUILD.matches("[0-9]+[.][0-9]+[.][0-9]+(-dev)?"))
            throw new IllegalStateException("Unexpected runtime or build version");
        System.setProperty("glass.platform", "Headless");
        System.setProperty("prism.order", "sw");
        var ready = new java.util.concurrent.CompletableFuture<Boolean>();
        javafx.application.Platform.startup(() -> {
            try {
                new javafx.scene.Scene(new javafx.scene.control.Label(WorkspaceBrand.TITLE)).getRoot().applyCss();
                ready.complete(true);
            } catch (Throwable error) {
                ready.completeExceptionally(error);
            }
        });
        try {
            ready.orTimeout(30, java.util.concurrent.TimeUnit.SECONDS).join();
        } finally {
            javafx.application.Platform.exit();
        }
    }
}
