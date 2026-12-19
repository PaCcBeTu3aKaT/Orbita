package workspace;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

class AcademyPollTest {
    @TempDir Path temp;
    @Test void fiveMinuteIntervalAndNoParallelRequestForSameProfile(){
        assertEquals(5,AcademyPoll.INTERVAL_MINUTES);
        Path a=temp.resolve("a"),b=temp.resolve("b");
        assertTrue(AcademyPoll.tryStart(a));
        try{
            assertTrue(AcademyPoll.running(a));
            assertFalse(AcademyPoll.tryStart(a.resolve(".")));
            assertTrue(AcademyPoll.tryStart(b));
        }finally{AcademyPoll.finish(a);AcademyPoll.finish(b);}
        assertTrue(AcademyPoll.tryStart(a));AcademyPoll.finish(a);
    }
}
