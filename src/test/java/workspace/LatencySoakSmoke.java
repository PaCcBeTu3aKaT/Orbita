package workspace;

import javafx.application.Platform;
import javafx.scene.control.Dialog;
import javafx.stage.Stage;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Run with -Dglass.platform=Headless -Dprism.order=sw or a real display. */
public final class LatencySoakSmoke {
    public static void main(String[] args)throws Exception{
        int seconds=Integer.getInteger("jw.soak.seconds",120);
        Platform.startup(()->{});
        Stage[] stage=new Stage[1];
        var app=PerformanceProbe.fx(()->{stage[0]=new Stage();var a=new FxWorkspace();a.start(stage[0]);return a;});
        AtomicBoolean stop=new AtomicBoolean();
        var writerFailure=new java.util.concurrent.atomic.AtomicReference<Exception>();
        var changes=new java.util.concurrent.atomic.AtomicInteger();
        Thread writer=null;
        try{
            PerformanceProbe.waitFor(()->PerformanceProbe.field(app,"store")!=null&&!(boolean)PerformanceProbe.field(app,"busy"));
            var ws=PerformanceProbe.fx(()->(WorkspaceStore)PerformanceProbe.field(app,"store"));
            Path dir=Files.createDirectory(ws.root.resolve("Soak"));
            for(int i=0;i<2000;i++)Files.writeString(dir.resolve("file-"+i+".txt"),"file "+i);
            Path sheet=dir.resolve("table.xlsx");
            try(var in=LatencySoakSmoke.class.getResourceAsStream("/workspace/examples/table.xlsx")){
                Files.copy(Objects.requireNonNull(in),sheet);
            }
            PerformanceProbe.fx(()->{PerformanceProbe.invoke(app,"show",String.class,"Директории");PerformanceProbe.invoke(app,"go",Path.class,dir);return null;});
            writer=Thread.ofPlatform().name("orbita-soak-file-writer").start(()->{
                int i=0;
                try{while(!stop.get()){
                    Files.writeString(dir.resolve("file-"+(i++%2000)+".txt"),"updated "+i);
                    changes.incrementAndGet();Thread.sleep(25);
                }}catch(Exception ex){if(!stop.get())writerFailure.set(ex);}
            });
            var samples=new ArrayList<Long>();int cycles=0,previews=0;
            long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(seconds);
            String[] pages={"Задания","Календарь","Заметки","Директории"};
            while(System.nanoTime()<deadline){
                var page=pages[cycles%pages.length];
                long t=System.nanoTime();
                PerformanceProbe.fx(()->{PerformanceProbe.invoke(app,"show",String.class,page);return null;});
                samples.add(TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-t));
                if(cycles%12==3){
                    PerformanceProbe.fx(()->{PerformanceProbe.invoke(app,"previewPath",Path.class,sheet);return null;});
                    PerformanceProbe.waitFor(()->stage[0].isShowing()&&PerformanceProbe.field(app,"quickDialog") instanceof Dialog<?> d&&d.isShowing()&&d.getDialogPane().lookup(".office-sheet")!=null);
                    PerformanceProbe.fx(()->{((Dialog<?>)PerformanceProbe.field(app,"quickDialog")).close();return null;});
                    previews++;
                }
                cycles++;
                Thread.sleep(150);
            }
            if(writerFailure.get()!=null)throw new AssertionError("File writer failed",writerFailure.get());
            if(changes.get()<seconds*5||previews==0)throw new AssertionError("Insufficient workload");
            System.out.println("SOAK file changes="+changes.get());
            Collections.sort(samples);
            System.out.printf(Locale.ROOT,"SOAK seconds=%d switches=%d previews=%d p50=%dms p95=%dms max=%dms%n",seconds,cycles,previews,samples.get(samples.size()/2),samples.get((samples.size()-1)*95/100),samples.getLast());
            System.out.println(FxLatencyMonitor.summary());
            // Verify that the running application's monitor catches a real FX-thread stall.
            Path log=Path.of(System.getProperty("user.home"),".orbita-diagnostics/ui-latency.log");
            long before=Files.isRegularFile(log)?Files.size(log):0;
            PerformanceProbe.fx(()->{Thread.sleep(750);return null;});
            Thread.sleep(500);
            if(!Files.isRegularFile(log)||Files.size(log)<=before||!Files.readString(log).contains("delay="))
                throw new AssertionError("UI stall not captured");
            System.out.println("PASS JavaFX soak and diagnostics");
        }finally{
            stop.set(true);if(writer!=null)writer.join(3000);
            PerformanceProbe.fx(()->{app.stop();stage[0].close();Platform.exit();return null;});
        }
    }
}
