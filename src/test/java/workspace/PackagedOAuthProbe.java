package workspace;

/** Runs with the actual application JAR, not the source resource directory. No real login. */
public final class PackagedOAuthProbe {
    public static void main(String[] args) throws Exception {
        var resource=CloudOAuth.class.getResource("/workspace/oauth-desktop.properties");
        if(resource==null||!resource.getProtocol().equals("jar"))throw new AssertionError("Expected OAuth configuration inside JAR");
        for(var provider:CloudOAuth.Provider.values())for(var purpose:CloudOAuth.Purpose.values()){
            var config=CloudOAuth.Config.load(provider,purpose);
            if(!config.configured()||(provider==CloudOAuth.Provider.GOOGLE&&config.clientSecret().isBlank()))throw new AssertionError("Missing desktop registration: "+provider+" / "+purpose);
            System.out.println("PASS packaged configuration: "+provider+" / "+purpose);
        }
        // A portable installation may share a directory with an old source checkout.
        // Stale developer settings must not override the packaged registration.
        var identity=CloudOAuth.Config.load(CloudOAuth.Provider.GOOGLE,CloudOAuth.Purpose.IDENTITY);
        var drive=CloudOAuth.Config.load(CloudOAuth.Provider.GOOGLE,CloudOAuth.Purpose.DRIVE);
        System.setProperty("ORBITA_GOOGLE_CLIENT_ID","stale-source-client");
        System.setProperty("ORBITA_GOOGLE_DRIVE_CLIENT_ID","stale-source-drive-client");
        try {
            if(!identity.equals(CloudOAuth.Config.load(CloudOAuth.Provider.GOOGLE,CloudOAuth.Purpose.IDENTITY))||
                !drive.equals(CloudOAuth.Config.load(CloudOAuth.Provider.GOOGLE,CloudOAuth.Purpose.DRIVE)))
                throw new AssertionError("Stale source configuration overrides the package");
        } finally {
            System.clearProperty("ORBITA_GOOGLE_CLIENT_ID");
            System.clearProperty("ORBITA_GOOGLE_DRIVE_CLIENT_ID");
        }
        System.out.println("PASS packaged registration takes precedence over stale source configuration");
        new PackagedOAuthTest().bothProvidersHaveDesktopConfigurationAndGeneratePkceRequests();
        System.out.println("PASS URL and PKCE generation from actual JAR; no live account tested");
    }
}
