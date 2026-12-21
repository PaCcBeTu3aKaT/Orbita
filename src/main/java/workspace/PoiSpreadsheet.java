package workspace;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.locks.ReentrantLock;

/** Optional Apache POI adapter, isolated in a bounded child JVM. */
final class PoiSpreadsheet {
    private static final ReentrantLock LOCK=new ReentrantLock();
    private static Process process;private static DataInputStream input;private static DataOutputStream output;private static long lastUse;private static int requests;private static volatile long workerPid;
    private static final ObjectMapper JSON=PoiSpreadsheetWorker.mapper();
    static {Runtime.getRuntime().addShutdownHook(Thread.ofPlatform().unstarted(PoiSpreadsheet::close));var timer=Executors.newSingleThreadScheduledExecutor(r->{Thread t=new Thread(r,"orbita-office-idle");t.setDaemon(true);return t;});timer.scheduleWithFixedDelay(()->{if(LOCK.tryLock())try{if(process!=null&&System.nanoTime()-lastUse>TimeUnit.SECONDS.toNanos(PerformancePolicy.mode().idleSeconds))closeLocked();}finally{LOCK.unlock();}},5,5,TimeUnit.SECONDS);}
    private static void start()throws IOException{closeLocked();process=PreviewBackend.EXCEL.start();input=new DataInputStream(new BufferedInputStream(process.getInputStream()));output=new DataOutputStream(new BufferedOutputStream(process.getOutputStream()));requests=0;workerPid=process.pid();lastUse=System.nanoTime();}
    private static void request(Path path,Path destination)throws IOException{
        try{LOCK.lockInterruptibly();}catch(InterruptedException e){Thread.currentThread().interrupt();throw new InterruptedIOException("Просмотр отменён");}
        try {
            try { exchange(path,destination); }
            catch (IOException failure) {
                if (!PreviewBackend.EXCEL.retryOnJvm(failure)) throw failure;
                Files.deleteIfExists(destination);
                exchange(path,destination);
            }
        } finally { LOCK.unlock(); }
    }
    private static void exchange(Path path,Path destination)throws IOException{
        try{if(process==null||!process.isAlive()||requests>=20)start();DataInputStream in=input;DataOutputStream out=output;
            FutureTask<Void> response=new FutureTask<>(()->{out.writeUTF(path.toAbsolutePath().normalize().toString());out.writeUTF(destination.toString());out.flush();boolean ok=in.readBoolean();String result=in.readUTF();if(!ok)throw new IOException(result);return null;});Thread.ofVirtual().start(response);
            long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(40);for(;;)try{response.get(100,TimeUnit.MILLISECONDS);requests++;return;}catch(TimeoutException ex){if(System.nanoTime()>deadline||Files.exists(destination)&&Files.size(destination)>24L*1024*1024){response.cancel(true);throw new IOException("Превышен лимит времени или вывода Excel");}}catch(ExecutionException ex){throw new IOException("Excel: "+Objects.toString(ex.getCause().getMessage(),"Ошибка"),ex.getCause());}
        }catch(InterruptedException ex){closeLocked();Thread.currentThread().interrupt();throw new InterruptedIOException("Просмотр отменён");}catch(IOException|RuntimeException ex){closeLocked();throw ex;}finally{lastUse=System.nanoTime();}
    }
    // Keep only the last small, immutable preview. Verify content even on coarse timestamps.
    private record Cached(Path path,String digest,OfficePreview.Workbook book){}
    private static volatile Cached cached;
    private static volatile long cacheEpoch;
    static synchronized void clearCache(){cacheEpoch++;cached=null;}
    static void close(){LOCK.lock();try{clearCache();closeLocked();}finally{LOCK.unlock();}}
    private static void closeLocked(){Process old=process;process=null;input=null;output=null;requests=0;workerPid=0;if(old!=null){old.descendants().forEach(ProcessHandle::destroyForcibly);old.destroyForcibly();}}
    static long pid(){return workerPid;}
    static boolean available(){try{Class.forName("org.apache.poi.ss.usermodel.WorkbookFactory",false,PoiSpreadsheet.class.getClassLoader());return true;}catch(ClassNotFoundException|LinkageError ex){return false;}}
    static OfficePreview.Workbook read(Path path)throws IOException{
        if(!available())throw new IOException("Для просмотра XLS требуется Apache POI. Проверьте комплект библиотек Орбиты.");
        path=path.toAbsolutePath().normalize();
        long size=Files.size(path);
        if(size>80L*1024*1024)throw new IOException("Книга больше 80 МБ");
        long epoch=cacheEpoch;
        String digest=size<=8L*1024*1024?Disk.hash(path):null;
        Cached last=cached;
        if(last!=null&&last.path().equals(path)&&last.digest().equals(digest))return last.book();
        Path dir=Files.createTempDirectory("jw-poi-");
        try{Path out=dir.resolve("book.json");request(path,out);if(!Files.isRegularFile(out)||Files.size(out)>24L*1024*1024)throw new IOException("Лимит данных Excel");
            var book=JSON.readValue(out.toFile(),OfficePreview.Workbook.class);
            if(digest!=null&&Files.size(out)<=1024*1024&&digest.equals(Disk.hash(path)))
                synchronized(PoiSpreadsheet.class){if(epoch==cacheEpoch)cached=new Cached(path,digest,book);}
            return book;
        }finally{PreviewProcess.removeTree(dir);}
    }
}
