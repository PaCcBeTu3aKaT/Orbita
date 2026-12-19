package workspace;

import org.junit.jupiter.api.Test;
import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.jupiter.api.Assertions.*;

class OAuthCancellationTest {
    private static CloudOAuth.Config config(){return new CloudOAuth.Config(CloudOAuth.Provider.GOOGLE,CloudOAuth.Purpose.IDENTITY,"fixture-client","fixture-secret",0);}
    @Test void scopeDenialResponseIsDeliveredBeforeListenerCloses()throws Exception{
        var failure=assertThrows(CloudOAuth.AuthorizationFailure.class,()->CloudOAuth.authorize(config(),url->{try{
            var query=CloudOAuth.parse(URI.create(url).getRawQuery());
            var uri=URI.create(query.get("redirect_uri")+"?state="+CloudOAuth.enc(query.get("state"))+"&error=invalid_scope");
            var response=HttpClient.newHttpClient().send(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(2)).GET().build(),HttpResponse.BodyHandlers.ofString());
            assertEquals(400,response.statusCode());
            assertTrue(response.body().contains("invalid_scope"));
        }catch(IOException ex){throw new UncheckedIOException(ex);}catch(InterruptedException ex){Thread.currentThread().interrupt();throw new IllegalStateException(ex);}}));
        assertTrue(failure.getMessage().contains("invalid_scope"));
    }
    @Test void cancelledCallbackClosesListenerAndNeverExchangesToken()throws Exception{
        var cancelled=new AtomicBoolean();var redirect=new java.util.concurrent.atomic.AtomicReference<URI>();
        assertThrows(InterruptedIOException.class,()->CloudOAuth.authorize(config(),url->{try{redirect.set(URI.create(CloudOAuth.parse(URI.create(url).getRawQuery()).get("redirect_uri")));}catch(IOException ex){throw new UncheckedIOException(ex);}cancelled.set(true);},cancelled::get));
        assertNotNull(redirect.get());
        var http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
        assertThrows(IOException.class,()->http.send(HttpRequest.newBuilder(redirect.get()).timeout(Duration.ofSeconds(2)).GET().build(),HttpResponse.BodyHandlers.discarding()));
    }
    @Test void loopbackRejectsWrongStateAndHonorsProviderDenial()throws Exception{
        var failure=assertThrows(IOException.class,()->CloudOAuth.authorize(config(),url->{try{
            var query=CloudOAuth.parse(URI.create(url).getRawQuery());var redirect=query.get("redirect_uri");var http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
            var bad=http.send(HttpRequest.newBuilder(URI.create(redirect+"?state=wrong&code=not-used")).timeout(Duration.ofSeconds(2)).GET().build(),HttpResponse.BodyHandlers.discarding());assertEquals(400,bad.statusCode());
            var denied=http.send(HttpRequest.newBuilder(URI.create(redirect+"?state="+CloudOAuth.enc(query.get("state"))+"&error=access_denied")).timeout(Duration.ofSeconds(2)).GET().build(),HttpResponse.BodyHandlers.discarding());assertEquals(400,denied.statusCode());
        }catch(IOException ex){throw new UncheckedIOException(ex);}catch(InterruptedException ex){Thread.currentThread().interrupt();throw new IllegalStateException(ex);}}));assertTrue(failure.getMessage().contains("Доступ не предоставлен"));
    }
}
