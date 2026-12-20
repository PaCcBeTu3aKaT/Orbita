package workspace;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ru.javajournal.core.api.TopAcademySource;
import ru.javajournal.core.service.WorkSubmission;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SubmissionRetryTest {
    @TempDir Path root;

    private static SubmissionDrafts.Draft draft(boolean uncertain) {
        return new SubmissionDrafts.Draft(List.of("answer.pdf"),"Ответ","02","00",4,List.of(1),"Отзыв",uncertain);
    }

    @Test void explicit401PreservesDraftAndPermitsManualRetry() throws Exception {
        var drafts=new SubmissionDrafts(root);
        var original=draft(false);
        assertThrows(TopAcademySource.AuthException.class,()->drafts.send("42",original,()->{
            assertTrue(drafts.load("42").uncertain());
            throw new TopAcademySource.AuthException("HTTP 401");
        }));
        assertEquals(original,drafts.load("42"));
        var result=drafts.send("42",drafts.load("42"),()->new WorkSubmission.Result("123",true));
        assertEquals("123",result.submissionId());
        // Until the server receipt and status are durably persisted, keep the safety flag.
        assertTrue(drafts.load("42").uncertain());
    }

    @Test void explicit403PreservesInput() throws Exception {
        var drafts=new SubmissionDrafts(root);
        var original=draft(false);
        assertThrows(TopAcademySource.AccessDeniedException.class,()->drafts.send("42",original,()->{
            throw new TopAcademySource.AccessDeniedException("HTTP 403");
        }));
        assertEquals(original,drafts.load("42"));
    }

    @Test void timeoutKeepsUncertainDraft() throws Exception {
        var drafts=new SubmissionDrafts(root);
        var original=draft(false);
        assertThrows(IOException.class,()->drafts.send("42",original,()->{throw new IOException("Timeout");}));
        assertEquals(draft(true),drafts.load("42"));
    }

    @Test void priorUncertaintyIsNotClearedByLaterRejection() throws Exception {
        var drafts=new SubmissionDrafts(root);
        assertThrows(TopAcademySource.AuthException.class,()->drafts.send("42",draft(true),()->{throw new TopAcademySource.AuthException("HTTP 401");}));
        assertEquals(draft(true),drafts.load("42"));
    }

    @Test void newDraftRequiresExplicitTimeAndTeacherAnswerOrFile() {
        var empty=SubmissionDrafts.Draft.empty();
        assertEquals("",empty.hours());assertEquals("",empty.minutes());assertEquals(0,empty.rating());
        assertThrows(IllegalArgumentException.class,()->WorkSubmission.parseDuration("",""));
        assertThrows(IllegalArgumentException.class,()->WorkSubmission.parseDuration("02",""));
        assertThrows(IllegalArgumentException.class,()->WorkSubmission.parseDuration("00","00"));
        assertThrows(IllegalArgumentException.class,()->WorkSubmission.parseDuration("01","60"));
        assertEquals(new WorkSubmission.Duration(2,0),WorkSubmission.parseDuration("02","00"));
        assertEquals(new WorkSubmission.Duration(0,30),WorkSubmission.parseDuration("0","30"));
        assertThrows(IllegalArgumentException.class,()->new WorkSubmission.Form("42",0,List.of(),"  ",0,30,4,"Только отзыв"));
        assertThrows(IllegalArgumentException.class,()->new WorkSubmission.Form("42",0,List.of(),"Ответ",0,30,0,""));
        assertDoesNotThrow(()->new WorkSubmission.Form("42",0,List.of(),"Ответ",0,30,4,""));
        assertDoesNotThrow(()->new WorkSubmission.Form("42",0,List.of(root.resolve("file.pdf")),"",0,30,4,""));
    }

    @Test void rejectedFormKeepsFilesAndOriginalUncertainty()throws Exception{
        var drafts=new SubmissionDrafts(root);
        for(int code:List.of(400,413,415,422))for(boolean uncertain:List.of(false,true)){
            var original=draft(uncertain);
            assertThrows(TopAcademySource.SubmissionRejectedException.class,()->drafts.send("42",original,()->{
                throw new TopAcademySource.SubmissionRejectedException(code);
            }));
            assertEquals(original,drafts.load("42"));
        }
    }
}
