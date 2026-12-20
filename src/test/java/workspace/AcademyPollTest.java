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

    @Test void submissionAndRefreshExcludeEachOtherAcrossWindows(){
        Path profile=temp.resolve("profile"),alias=profile.resolve(".");
        assertTrue(AcademyPoll.beginSubmission(profile,"42"));
        try{
            assertTrue(AcademyPoll.running(alias));
            assertTrue(AcademyPoll.submitting(alias,"42"));
            assertFalse(AcademyPoll.submitting(alias,"43"));
            assertFalse(AcademyPoll.tryStart(alias));
            assertFalse(AcademyPoll.beginSubmission(alias,"42"));
            AcademyPoll.finish(profile);
            AcademyPoll.finishSubmission(profile,"43");
            assertTrue(AcademyPoll.submitting(alias,"42"));
        }finally{AcademyPoll.finishSubmission(alias,"42");}
        assertTrue(AcademyPoll.tryStart(alias));
        try{assertFalse(AcademyPoll.beginSubmission(profile,"42"));}
        finally{AcademyPoll.finish(profile);}
        assertFalse(AcademyPoll.running(profile));
    }
}
