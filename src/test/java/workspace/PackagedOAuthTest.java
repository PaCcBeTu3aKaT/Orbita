package workspace;

import org.junit.jupiter.api.Test;
import java.net.URI;
import static org.junit.jupiter.api.Assertions.*;

class PackagedOAuthTest {
    private static final class BrowserProbe extends RuntimeException { }
    @Test void bothProvidersHaveDesktopConfigurationAndGeneratePkceRequests() throws Exception {
        assertNotNull(CloudOAuth.class.getResource("oauth-desktop.properties"));
        for (var provider : CloudOAuth.Provider.values()) for(var purpose:CloudOAuth.Purpose.values()) {
            var loaded=CloudOAuth.Config.load(provider,purpose);
            // Public source deliberately omits the Google secret. Exercise URL construction
            // with a synthetic registration instead of treating an incomplete one as valid.
            if(!loaded.configured())assertEquals(CloudOAuth.Provider.GOOGLE,provider);
            var config=loaded.configured()?loaded:new CloudOAuth.Config(provider,purpose,"fixture-client","fixture-secret",0);
            assertThrows(BrowserProbe.class,()->CloudOAuth.authorize(config,url->{
                URI uri=URI.create(url);
                try {
                    var query=CloudOAuth.parse(uri.getRawQuery());
                    assertEquals("S256",query.get("code_challenge_method"));
                    assertEquals("code",query.get("response_type"));
                    assertTrue(query.get("redirect_uri").startsWith("http://127.0.0.1:"));
                    assertTrue(query.get("redirect_uri").endsWith("/orbita/oauth"));
                    assertTrue(query.get("state").length()>30);
                    if(provider==CloudOAuth.Provider.YANDEX){
                        assertEquals("http://127.0.0.1:53682/orbita/oauth",query.get("redirect_uri"));
                        assertEquals(config.clientId(),query.get("client_id"));
                        assertEquals(purpose==CloudOAuth.Purpose.DRIVE
                            ?java.util.Set.of("login:info","login:email","cloud_api:disk.read","cloud_api:disk.write","cloud_api:disk.info")
                            :java.util.Set.of("login:info"),java.util.Set.of(query.get("scope").split(" ")));
                        assertFalse(query.containsKey("client_secret"));
                    }
                    assertEquals(purpose==CloudOAuth.Purpose.DRIVE,query.get("scope").contains(provider==CloudOAuth.Provider.GOOGLE?"/auth/drive":"cloud_api:disk.write"));
                } catch(java.io.IOException e){throw new AssertionError(e);}
                throw new BrowserProbe();
            }));
        }
    }
}
