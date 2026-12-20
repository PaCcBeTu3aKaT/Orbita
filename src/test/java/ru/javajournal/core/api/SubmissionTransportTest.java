package ru.javajournal.core.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import ru.javajournal.core.model.HomeworkStatus;
import ru.javajournal.core.service.WorkSubmission;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import okhttp3.MultipartBody;
import okio.Buffer;
import static org.junit.jupiter.api.Assertions.*;

class SubmissionTransportTest {
    private final ObjectMapper json=new ObjectMapper();
    private static WorkSubmission.Form form(){return new WorkSubmission.Form("42",0,List.of(),"ответ",0,30,4,List.of(1,3),"отзыв");}
    private static String part(MultipartBody body,String name)throws IOException{
        for(var part:body.parts())if(part.headers().get("Content-Disposition").contains("name=\""+name+"\"")){Buffer buffer=new Buffer();part.body().writeTo(buffer);return buffer.readUtf8();}
        throw new AssertionError("Missing part: "+name);
    }
    @Test void defaultTimeAndFeedbackContractWithoutNetwork()throws Exception{
        var form=form();var calls=new AtomicInteger();
        try(var prepared=WorkSubmission.prepare(form)){
            var result=TopAcademySource.submitPrepared(form,prepared,"test-token",request->{
                int n=calls.incrementAndGet();var buffer=new Buffer();request.body().writeTo(buffer);String body=buffer.readUtf8();
                if(n==1){assertTrue(request.url().encodedPath().endsWith("/homework/operations/create"));assertEquals("30",part((MultipartBody)request.body(),"spentTimeMin"));assertEquals("0",part((MultipartBody)request.body(),"spentTimeHour"));assertTrue(body.contains("ответ"));return json.readTree("{\"data\":{\"id\":\"accepted\"}}");}
                assertTrue(request.url().encodedPath().endsWith("/homework/evaluation/operations/save"));assertTrue(body.contains("\"tags\":[1,3]"));return json.createObjectNode();
            });assertEquals("accepted",result.submissionId());assertTrue(result.reviewSaved());assertEquals(2,calls.get());
        }
    }
    @Test void partialSuccessNeverRepeatsCreate()throws Exception{
        var form=form();var calls=new AtomicInteger();try(var prepared=WorkSubmission.prepare(form)){
            var result=TopAcademySource.submitPrepared(form,prepared,"test-token",request->{if(calls.incrementAndGet()==1)return json.readTree("{\"id\":123}");throw new IOException("feedback unavailable");});
            assertEquals("123",result.submissionId());assertFalse(result.reviewSaved());assertEquals(2,calls.get());
        }
    }
    @Test void unknownAndMissingIdDoNotRetryOrSendFeedback()throws Exception{
        var form=form();try(var prepared=WorkSubmission.prepare(form)){
            var calls=new AtomicInteger();assertThrows(IOException.class,()->TopAcademySource.submitPrepared(form,prepared,"test-token",request->{calls.incrementAndGet();throw new IOException("connection lost");}));assertEquals(1,calls.get());
            assertThrows(IOException.class,()->TopAcademySource.submitPrepared(form,prepared,"test-token",request->{calls.incrementAndGet();return json.createObjectNode();}));assertEquals(2,calls.get());
        }
    }
    @Test void explicitCreateRejectionIsNotAnUnknownResultAndNeverResends()throws Exception{
        var form=form();var calls=new AtomicInteger();
        try(var prepared=WorkSubmission.prepare(form)){
            var expired=new TopAcademySource.AuthException("HTTP 401");
            assertSame(expired,assertThrows(TopAcademySource.AuthException.class,()->TopAcademySource.submitPrepared(form,prepared,"test-token",request->{calls.incrementAndGet();throw expired;})));
            var denied=new TopAcademySource.AccessDeniedException("HTTP 403");
            assertSame(denied,assertThrows(TopAcademySource.AccessDeniedException.class,()->TopAcademySource.submitPrepared(form,prepared,"test-token",request->{calls.incrementAndGet();throw denied;})));
            assertEquals(2,calls.get());
        }
    }
    @Test void expiredSessionDuringFeedbackDoesNotUndoAcceptedCreate()throws Exception{
        var calls=new AtomicInteger();var form=form();
        try(var prepared=WorkSubmission.prepare(form)){
            var result=TopAcademySource.submitPrepared(form,prepared,"test-token",request->{
                if(calls.incrementAndGet()==1)return json.readTree("{\"id\":123}");
                throw new TopAcademySource.AuthException("HTTP 401");
            });
            assertEquals("123",result.submissionId());assertFalse(result.reviewSaved());assertEquals(2,calls.get());
        }
    }
    @Test void returnedStatusOverridesOldGrade()throws Exception{
        var node=json.readTree("{\"id\":42,\"status\":1,\"status_name\":\"Возвращено на доработку\",\"mark\":3}");
        assertEquals(HomeworkStatus.returned,TopAcademySource.parseHomework(node,1,"42").status());
    }
    @Test void accessDenialIsNotTreatedAsEmptyPagination()throws Exception{
        assertThrows(TopAcademySource.AccessDeniedException.class,()->TopAcademySource.collectHomework((type,status,page)->{throw new TopAcademySource.AccessDeniedException("403");}));
    }

    @Test void onlyDefiniteFormRejectionsAllowImmediateCorrection()throws Exception{
        for(int status:new int[]{400,401,403,408,409,413,415,422,500,503}){
            var calls=new AtomicInteger();
            var client=new okhttp3.OkHttpClient.Builder().addInterceptor(chain->{
                calls.incrementAndGet();
                return new okhttp3.Response.Builder().request(chain.request()).protocol(okhttp3.Protocol.HTTP_1_1)
                    .message("test").code(status).body(okhttp3.ResponseBody.create("{}",okhttp3.MediaType.get("application/json"))).build();
            }).build();
            try(var prepared=WorkSubmission.prepare(form())){
                var ex=assertThrows(IOException.class,()->TopAcademySource.submitPrepared(form(),prepared,"test",
                    req->TopAcademySource.execute(client,req)));
                assertEquals(1,calls.get());
                switch(status){
                    case 400,413,415,422->assertInstanceOf(TopAcademySource.SubmissionRejectedException.class,ex);
                    case 401->assertInstanceOf(TopAcademySource.AuthException.class,ex);
                    case 403->assertInstanceOf(TopAcademySource.AccessDeniedException.class,ex);
                    default->assertEquals(IOException.class,ex.getClass());
                }
            }
        }
    }
    @Test void invalidReceiptsNeverTriggerFeedback()throws Exception{
        for(String body:List.of("{\"id\":false}","{\"id\":0}","{\"id\":{\"name\":\"error\"}}","{\"data\":{\"id\":-1}}")){
            var calls=new AtomicInteger();
            try(var prepared=WorkSubmission.prepare(form())){
                assertThrows(IOException.class,()->TopAcademySource.submitPrepared(form(),prepared,"test",req->{
                    calls.incrementAndGet();return json.readTree(body);
                }));
                assertEquals(1,calls.get());
            }
        }
    }

    @Test void negativeFeedbackResponseDoesNotInvalidateReceipt()throws Exception{
        for(String reply:List.of("false","null","{\"success\":false}")){
            var calls=new AtomicInteger();
            try(var prepared=WorkSubmission.prepare(form())){
                var result=TopAcademySource.submitPrepared(form(),prepared,"test",req->
                    json.readTree(calls.incrementAndGet()==1?"{\"id\":123}":reply));
                assertEquals(2,calls.get());
                assertEquals("123",result.submissionId());assertFalse(result.reviewSaved());
            }
        }
    }
}
