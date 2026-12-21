package workspace;
import java.io.*;import java.nio.file.*;import java.util.*;import java.util.concurrent.*;import java.util.concurrent.locks.ReentrantLock;
/** Warm, bounded PDF helper. One request at a time; kill on cancellation, timeout or protocol failure. */
final class PreviewEngine {
 private static final ReentrantLock LOCK=new ReentrantLock();private static Process process;private static DataInputStream input;private static DataOutputStream output;private static int requests;private static volatile long pid;private static volatile long lastElapsed;private static long lastUse;
 static void prewarm(){if(!PdfPreview.pdfBoxAvailable()||!LOCK.tryLock())return;try{if(process==null||!process.isAlive()){start();pdf(List.of("--warmup","-","-"),15,null,0);}lastUse=System.nanoTime();}catch(IOException ex){System.err.println("Orbita: PDF warmup unavailable: "+ex.getMessage());}finally{LOCK.unlock();}}
 static {Runtime.getRuntime().addShutdownHook(Thread.ofPlatform().unstarted(PreviewEngine::close));var timer=Executors.newSingleThreadScheduledExecutor(r->{Thread t=new Thread(r,"orbita-preview-idle");t.setDaemon(true);return t;});timer.scheduleWithFixedDelay(()->{if(LOCK.tryLock())try{if(process!=null&&System.nanoTime()-lastUse>TimeUnit.SECONDS.toNanos(PerformancePolicy.mode().idleSeconds))closeLocked();}finally{LOCK.unlock();}},5,5,TimeUnit.SECONDS);}
 private static void start()throws IOException{closeLocked();process=PreviewBackend.PDF.start();input=new DataInputStream(new BufferedInputStream(process.getInputStream()));output=new DataOutputStream(new BufferedOutputStream(process.getOutputStream()));requests=0;pid=process.pid();lastUse=System.nanoTime();}
 static String pdf(List<String> args,int seconds,Path monitored,long limit)throws IOException{
    try { LOCK.lockInterruptibly(); }
    catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new InterruptedIOException("Просмотр отменён"); }
    try {
        try { return exchange(args,seconds,monitored,limit); }
        catch (IOException failure) {
            if (!PreviewBackend.PDF.retryOnJvm(failure)) throw failure;
            return exchange(args,seconds,monitored,limit);
        }
    } finally { LOCK.unlock(); }
 }
 private static String exchange(List<String> args,int seconds,Path monitored,long limit)throws IOException{
    long start=System.nanoTime();try{if(process==null||!process.isAlive()||requests>=40)start();DataInputStream in=input;DataOutputStream out=output;var response=new FutureTask<String>(()->{out.writeInt(args.size());for(String arg:args)out.writeUTF(arg);out.flush();boolean ok=in.readBoolean();String result=in.readUTF();if(!ok)throw new IOException(result);return result;});Thread.ofVirtual().start(response);long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(seconds);for(;;){try{String result=response.get(100,TimeUnit.MILLISECONDS);requests++;if(monitored!=null&&Files.exists(monitored)&&Files.size(monitored)>limit)throw new IOException("Лимит вывода просмотрщика");return result;}catch(TimeoutException e){if(System.nanoTime()>deadline||monitored!=null&&Files.exists(monitored)&&Files.size(monitored)>limit){response.cancel(true);throw new IOException("Превышен лимит времени или вывода просмотрщика");}}catch(ExecutionException e){throw new IOException(java.util.Objects.toString(e.getCause().getMessage(),"Ошибка PDF"),e.getCause());}}}catch(InterruptedException e){closeLocked();Thread.currentThread().interrupt();throw new InterruptedIOException("Просмотр отменён");}catch(IOException|RuntimeException e){closeLocked();throw e;}finally{lastElapsed=TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start);lastUse=System.nanoTime();}}
 static long pid(){return pid;}static long lastElapsedMillis(){return lastElapsed;}
 static void close(){LOCK.lock();try{closeLocked();}finally{LOCK.unlock();}}
 private static void closeLocked(){Process old=process;process=null;requests=0;pid=0;if(old!=null){old.descendants().forEach(ProcessHandle::destroyForcibly);old.destroyForcibly();}input=null;output=null;}
}
