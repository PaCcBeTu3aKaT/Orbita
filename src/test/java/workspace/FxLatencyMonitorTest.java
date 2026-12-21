package workspace;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import jdk.jfr.consumer.RecordingFile;
import java.nio.file.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

class FxLatencyMonitorTest {
    @TempDir Path temp;
    @Test void blockedQueueIsBoundedAndRecordsJfrWithThreadState() throws Exception {
        var queue=new LinkedBlockingQueue<Runnable>();
        var monitor=new FxLatencyMonitor(Thread.currentThread(),queue::add,temp);
        try{
            Runnable first=queue.poll(15,TimeUnit.SECONDS);
            assertNotNull(first);
            Path recording=temp.resolve("ui-latency.jfr");
            long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(15);
            while(!Files.exists(recording)&&System.nanoTime()<deadline)Thread.sleep(25);
            assertTrue(Files.exists(recording),"JFR was not saved");
            assertEquals(0,queue.size(),"Do not enqueue repeated heartbeats while stalled");
            assertTrue(Files.readString(temp.resolve("ui-latency.log")).contains("state="));
            try(var file=new RecordingFile(recording)){
                boolean found=false;
                while(file.hasMoreEvents()){
                    var event=file.readEvent();
                    if(event.getEventType().getName().equals("orbita.JavaFxStall")){
                        assertTrue(event.getLong("delayMillis")>=200);
                        assertFalse(event.getString("stack").isBlank());
                        found=true;
                    }
                }
                assertTrue(found,"custom stall event missing");
            }
            first.run();
            assertNotNull(queue.poll(5,TimeUnit.SECONDS),"heartbeat should resume");
        }finally{
            monitor.close();
            assertTrue(monitor.awaitShutdown());
        }
        // The initial snapshot precedes recovery. Closing must flush the pending event.
        assertTrue(Files.readString(temp.resolve("ui-latency.log")).contains("state=RECOVERED"));
        try(var file=new RecordingFile(temp.resolve("ui-latency.jfr"))){
            boolean recovered=false;
            while(file.hasMoreEvents()){
                var event=file.readEvent();
                if(event.getEventType().getName().equals("orbita.JavaFxStall")&&event.getBoolean("recovered")){
                    assertEquals("RECOVERED",event.getString("fxState"));
                    recovered=true;
                }
            }
            assertTrue(recovered,"Recovery lost during JFR dump cooldown");
        }
    }
    @Test void academicAndWorkspaceDisplayReadsDoNotWaitForWriteMonitor() throws Exception {
        var store=new AcademicStore(temp);
        var ws=new WorkspaceStore(temp);
        Path pinned=Files.writeString(temp.resolve("pin.txt"),"pin");
        ws.mark("pin",pinned,"1");
        try(var executor=Executors.newVirtualThreadPerTaskExecutor()){
            synchronized(store){synchronized(ws){
                assertEquals(1,executor.submit(()->ws.marksForDisplay("pin").size()).get(2,TimeUnit.SECONDS));
                assertTrue(executor.submit(()->store.notes().isEmpty()&&store.events().isEmpty()).get(2,TimeUnit.SECONDS));
            }}
        }
    }
}
