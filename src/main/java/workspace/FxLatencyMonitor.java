package workspace;

import javafx.application.Platform;
import jdk.jfr.*;
import java.lang.management.ManagementFactory;
import java.nio.file.*;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.logging.Logger;

/** One outstanding UI heartbeat for the entire process, including detached windows. */
final class FxLatencyMonitor implements AutoCloseable {
    private static final Logger LOG=Logger.getLogger(FxLatencyMonitor.class.getName());
    private static final long THRESHOLD=TimeUnit.MILLISECONDS.toNanos(200);
    private static FxLatencyMonitor active;
    static void start(){
        if(active==null&&!Boolean.getBoolean("jw.diagnostics.disabled"))
            active=new FxLatencyMonitor(Thread.currentThread(),Platform::runLater,
                    Path.of(System.getProperty("user.home"),".orbita-diagnostics"));
    }
    static void stop(){if(active!=null){active.close();active=null;}}
    static String summary(){
        var monitor=active;
        return monitor==null?"Автоматическая диагностика отключена":
                "Задержки UI ≥ 200 мс: "+monitor.stalls.get()+"; максимум: "+monitor.maxMillis.get()+" мс";
    }
    @Name("orbita.JavaFxStall") @Label("JavaFX queue stall") @Category("Orbita")
    @StackTrace(false)
    static final class StallEvent extends Event {
        @Timespan(Timespan.MILLISECONDS) long delayMillis;
        String fxState, stack, lockOwnerState;
        boolean recovered;
    }
    private static final class Beat {
        final long sent=System.nanoTime();
        volatile long completed;
        boolean reported;
    }
    private final Thread fx;
    private final java.util.function.Consumer<Runnable> dispatch;
    private final Path directory;
    private final ScheduledExecutorService worker=Executors.newSingleThreadScheduledExecutor(r->
            Thread.ofPlatform().daemon().name("orbita-ui-watchdog").unstarted(r));
    private final AtomicLong stalls=new AtomicLong(),maxMillis=new AtomicLong();
    private Beat pending;
    private Recording recording;
    private long lastDump;
    private boolean dumpPending;
    private volatile boolean closed;

    FxLatencyMonitor(Thread fx,java.util.function.Consumer<Runnable> dispatch,Path directory){
        this.fx=fx;this.dispatch=dispatch;this.directory=directory;
        worker.execute(this::startRecording);
        worker.scheduleWithFixedDelay(this::safeTick,0,100,TimeUnit.MILLISECONDS);
    }
    private void startRecording(){
        try{
            recording=new Recording();
            recording.setName("Orbita UI latency");
            recording.setMaxAge(Duration.ofMinutes(5));
            recording.setMaxSize(8L*1024*1024);
            recording.enable(StallEvent.class);
            recording.enable("jdk.GarbageCollection");
            recording.enable("jdk.GCPhasePause");
            recording.enable("jdk.JavaMonitorEnter").withThreshold(Duration.ofMillis(100)).withStackTrace();
            recording.enable("jdk.ThreadPark").withThreshold(Duration.ofMillis(200)).withStackTrace();
            recording.start();
        }catch(RuntimeException|LinkageError ex){LOG.warning("JFR unavailable: "+ex.getClass().getSimpleName());if(recording!=null){recording.close();recording=null;}}
    }
    private void safeTick(){
        if(closed)return;
        try{tick();}catch(RuntimeException ex){LOG.warning("UI watchdog: "+ex.getClass().getSimpleName());}
    }
    private void tick(){
        if(dumpPending)maybeDump();
        if(!samplePending()||closed)return;
        Beat beat=new Beat();pending=beat;
        dispatch.accept(()->beat.completed=System.nanoTime());
    }
    private boolean samplePending(){
        if(pending!=null){
            long completed=pending.completed;
            long elapsed=(completed==0?System.nanoTime():completed)-pending.sent;
            if(elapsed>=THRESHOLD){
                maxMillis.accumulateAndGet(TimeUnit.NANOSECONDS.toMillis(elapsed),Math::max);
                if(!pending.reported){
                    pending.reported=true;stalls.incrementAndGet();
                    report(elapsed,completed!=0);
                }else if(completed!=0){report(elapsed,true);}
            }
            if(completed==0)return false;
            pending=null;
        }
        return true;
    }
    private void report(long elapsed,boolean recovered){
        var event=new StallEvent();event.delayMillis=TimeUnit.NANOSECONDS.toMillis(elapsed);
        event.recovered=recovered;
        // Never capture arguments, document names, lock identity strings or user values.
        if(!recovered){
            var info=ManagementFactory.getThreadMXBean().getThreadInfo(fx.threadId(),32);
            event.fxState=info==null?"UNKNOWN":info.getThreadState().name();
            var frames=new StringBuilder();
            if(info!=null){
                for(var frame:info.getStackTrace())frames.append(frame.getClassName()).append('.').append(frame.getMethodName()).append(':').append(frame.getLineNumber()).append('\n');
                if(info.getLockOwnerId()>0){
                    var owner=ManagementFactory.getThreadMXBean().getThreadInfo(info.getLockOwnerId(),12);
                    if(owner!=null){
                        event.lockOwnerState=owner.getThreadState().name();
                        frames.append("Lock owner:\n");
                        for(var frame:owner.getStackTrace())frames.append(frame.getClassName()).append('.').append(frame.getMethodName()).append(':').append(frame.getLineNumber()).append('\n');
                    }
                }
            }
            event.stack=frames.toString();
        }else event.fxState="RECOVERED";
        event.commit();
        dumpPending=true;
        try{
            Files.createDirectories(directory);
            Path log=directory.resolve("ui-latency.log");
            if(Files.exists(log)&&Files.size(log)>128*1024)Files.move(log,directory.resolve("ui-latency.previous.log"),StandardCopyOption.REPLACE_EXISTING);
            Files.writeString(log,Instant.now()+" delay="+event.delayMillis+"ms state="+event.fxState+" owner="+event.lockOwnerState+"\n"+(event.stack==null?"":event.stack),StandardOpenOption.CREATE,StandardOpenOption.APPEND);
            maybeDump();
        }catch(Exception ex){LOG.warning("UI diagnostic file: "+ex.getClass().getSimpleName());}
    }
    private void maybeDump(){
        long now=System.nanoTime();
        if(recording==null){dumpPending=false;return;}
        if(lastDump!=0&&now-lastDump<TimeUnit.SECONDS.toNanos(30))return;
        lastDump=now;
        try{
            Files.createDirectories(directory);
            Path temp=Files.createTempFile(directory,"latency-",".jfr");
            try{recording.dump(temp);Files.move(temp,directory.resolve("ui-latency.jfr"),StandardCopyOption.REPLACE_EXISTING);dumpPending=false;}
            finally{Files.deleteIfExists(temp);}
        }catch(Exception ex){LOG.warning("JFR dump: "+ex.getClass().getSimpleName());}
    }
    @Override public synchronized void close(){
        if(closed)return;
        closed=true;
        worker.execute(()->{
            try{
                samplePending();
                if(dumpPending){
                    lastDump=0; // Include recovery events still inside the normal dump interval.
                    maybeDump();
                }
            }finally{
                if(recording!=null){recording.close();recording=null;}
            }
        });
        worker.shutdown();
        // Keep the JVM alive briefly for the daemon writer, never block the FX thread.
        Thread.ofPlatform().daemon(false).name("orbita-diagnostics-exit").start(()->{
            try{awaitShutdown();}
            catch(InterruptedException ex){Thread.currentThread().interrupt();}
        });
    }
    boolean awaitShutdown() throws InterruptedException {
        return worker.awaitTermination(2,TimeUnit.SECONDS);
    }
}
