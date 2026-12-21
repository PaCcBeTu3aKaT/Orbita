package workspace;

import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.TextArea;
import javafx.scene.layout.BorderPane;
import javafx.stage.Stage;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/** Measure an actual JavaFX snapshot, including layout, using a local text PDF, XLSX or DOCX. */
public final class DocumentOpenBenchmark {
    private static <T> T fx(Callable<T> action)throws Exception{
        var task=new FutureTask<>(action);
        Platform.runLater(task);
        return task.get(45,TimeUnit.SECONDS);
    }
    private static long now(){return System.nanoTime();}
    public static void main(String[] args)throws Exception{
        Path file=Path.of(args[0]).toAbsolutePath();
        String ext=file.toString().substring(file.toString().lastIndexOf('.')).toLowerCase(Locale.ROOT);
        Platform.startup(()->{});
        try{
            var root=fx(()->{
                AppearanceFonts.load();
                var pane=new BorderPane();
                var stage=new Stage();
                stage.setScene(new Scene(pane,1000,680));
                stage.show();
                pane.getScene().snapshot(null);
                return pane;
            });
            for(int i=0;i<3;i++){
                long start=now();
                Object model=ext.equals(".pdf")?PdfPreview.raster(file,1,1400,""):OfficePreview.read(file,ext);
                long parsed=now();
                var view=fx(()->{
                    var node=model instanceof PdfPreview.Page page?new PagedPreviewView(file,page):
                        OfficePreviewView.create((OfficePreview.Document)model);
                    root.setCenter(node);
                    root.getScene().snapshot(null);
                    return node;
                });
                long frame=now();
                if(model instanceof PdfPreview.Page page&&!page.textReady()){
                    var field=PagedPreviewView.class.getDeclaredField("text");
                    field.setAccessible(true);
                    while(!fx(()->!((TextArea)field.get(view)).getText().isBlank())){
                        if(now()-frame>TimeUnit.SECONDS.toNanos(25))throw new AssertionError("Expected text on page one");
                        Thread.sleep(5);
                    }
                }
                long ready=now();
                fx(()->{if(view instanceof AutoCloseable closeable)closeable.close();root.setCenter(null);return null;});
                long all=ready;
                String detail;
                if(model instanceof PdfPreview.Page page){
                    if(page.count()>50)throw new IllegalArgumentException("Benchmark limited to 50 pages");
                    long scan=now();
                    for(int n=2;n<=page.count();n++)PdfPreview.read(file,n);
                    all+=now()-scan;
                    detail="pages="+page.count();
                }else if(model instanceof OfficePreview.Workbook book){
                    detail=book.engine()+" rows="+book.sheets().stream().mapToInt(s->s.rows().size()).sum()
                        +" limited="+book.sheets().stream().anyMatch(OfficePreview.Sheet::limited);
                }else{
                    var word=(OfficePreview.Word)model;
                    detail="blocks="+word.blocks().size()+" limited="+word.limited();
                }
                System.out.printf(Locale.ROOT,"%s %d model=%.1f frame=%.1f ready=%.1f all=%.1f %s%n",
                    ext,i,(parsed-start)/1e6,(frame-start)/1e6,(ready-start)/1e6,(all-start)/1e6,detail);
            }
        }finally{Platform.exit();PreviewEngine.close();PoiSpreadsheet.close();}
    }
}
