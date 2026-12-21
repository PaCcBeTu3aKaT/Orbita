package workspace;
import java.nio.file.*;
import java.util.*;
/** Compare first raster, subsequent text layer and combined rendering on the same warmed worker. */
public final class PdfSplitBenchmark {
    public static void main(String[] args)throws Exception {
        Path pdf=Path.of(args[0]).toAbsolutePath(),out=Files.createTempDirectory("orbita-pdf-split-");
        try{List<String> base=List.of(pdf.toString(),"1","1400",out.toString());List<String> raster=new ArrayList<>(base);raster.addFirst("--raster");List<String> layer=List.of("--layer",pdf.toString(),"1",out.toString());
            PreviewEngine.pdf(base,25,out.resolve("page.png"),24L*1024*1024);
            long[][] times=new long[3][7];for(int i=0;i<7;i++){
                long start=System.nanoTime();PreviewEngine.pdf(raster,25,out.resolve("page.png"),24L*1024*1024);times[0][i]=System.nanoTime()-start;
                start=System.nanoTime();PreviewEngine.pdf(layer,25,out.resolve("glyphs.bin"),8L*1024*1024);times[1][i]=System.nanoTime()-start;
                start=System.nanoTime();PreviewEngine.pdf(base,25,out.resolve("page.png"),24L*1024*1024);times[2][i]=System.nanoTime()-start;
            }for(long[] row:times)Arrays.sort(row);System.out.printf(Locale.ROOT,"PDF_SPLIT warm median raster_ms %.2f layer_ms %.2f combined_ms %.2f%n",times[0][3]/1e6,times[1][3]/1e6,times[2][3]/1e6);
        }finally{PreviewEngine.close();PreviewProcess.removeTree(out);}
    }
}
