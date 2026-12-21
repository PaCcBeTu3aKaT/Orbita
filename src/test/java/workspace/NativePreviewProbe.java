package workspace;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.apache.poi.ss.usermodel.Workbook;

/** Training and differential testing use only repository examples and generated data. */
public final class NativePreviewProbe {
    private static final Path EXAMPLES=Path.of("src/test/resources/workspace/examples").toAbsolutePath();

    public static void main(String[] args) throws Exception {
        boolean pdf=args[0].equals("pdf");
        Path root=Files.createTempDirectory("orbita-probe-");
        try {
            if(!pdf) for(String ext:List.of("xls","xlsx")){
                try(Workbook book=ext.equals("xls")?new org.apache.poi.hssf.usermodel.HSSFWorkbook():
                        new org.apache.poi.xssf.usermodel.XSSFWorkbook();
                    var stream=Files.newOutputStream(root.resolve("sample."+ext))){
                    var sheet=book.createSheet("Лист");
                    sheet.createFreezePane(1,1);
                    var row=sheet.createRow(0);
                    row.createCell(0).setCellValue(23);
                    row.createCell(1).setCellFormula("SUM(A1,19)");
                    row.createCell(2).setCellValue(true);
                    row.createCell(3).setCellValue("Привет");
                    sheet.addMergedRegion(new org.apache.poi.ss.util.CellRangeAddress(1,1,0,2));
                    book.write(stream);
                }
            }
            List<String> jvm=new ArrayList<>(List.of(Path.of(System.getProperty("java.home"),"bin","java").toString(),
                    "-Xms16m","-XX:+UseSerialGC","-XX:TieredStopAtLevel=1","-Djava.awt.headless=true"));
            if(args[1].equals("train"))jvm.add("-agentlib:native-image-agent=config-output-dir="+args[2]);
            jvm.addAll(List.of("-cp",args[3],pdf?"workspace.PdfBoxWorker":"workspace.PoiSpreadsheetWorker"));
            run(jvm,root,"jvm",pdf);
            if(args[1].equals("train"))return;
            run(new ArrayList<>(List.of(args[2])),root,"native",pdf);
            try(var files=Files.list(root.resolve("jvm"))){
                for(Path f:files.toList()){
                    Path other=root.resolve("native").resolve(f.getFileName());
                    // Jackson identity numbers and immutable-map order vary across processes.
                    var mapper=PoiSpreadsheetWorker.mapper();
                    boolean equal=pdf ? Files.mismatch(f,other)==-1 :
                        mapper.readValue(f.toFile(),OfficePreview.Workbook.class)
                            .equals(mapper.readValue(other.toFile(),OfficePreview.Workbook.class));
                    if(!equal)throw new IOException("Output mismatch: "+f.getFileName());
                }
            }
            System.out.println("PASS "+args[0]+" worker output parity");
        } finally { PreviewProcess.removeTree(root); }
    }

    private static void run(List<String> cmd,Path root,String mode,boolean pdf)throws Exception{
        Path dir=Files.createDirectory(root.resolve(mode));
        cmd.add(pdf?"-Xmx384m":"-Xmx512m");
        if(mode.equals("jvm"))Collections.swap(cmd,cmd.size()-1,cmd.size()-2);
        if(mode.equals("native"))cmd.addAll(List.of("-Djava.awt.headless=true","-Dorbita.preview.diagnostics=true"));
        cmd.add("--server");
        long start=System.nanoTime();
        Process p=new ProcessBuilder(cmd).redirectError(ProcessBuilder.Redirect.INHERIT).start();
        try {
            try(var out=new DataOutputStream(p.getOutputStream());var in=new DataInputStream(p.getInputStream())){
                String source=EXAMPLES.resolve(pdf?"example.pdf":"table.xlsx").toString();
                for(int i=0;i<6;i++){
                    if(pdf)request(in,out,true,source,"1","1000",dir.toString());
                    else request(in,out,false,source,dir.resolve("table.json").toString());
                    System.out.printf(Locale.ROOT,"%s %s request %d %.2f ms%n",pdf?"PDF":"Excel",mode,i,(System.nanoTime()-start)/1e6);
                    start=System.nanoTime();
                }
                if(pdf){
                    request(in,out,true,"--raster",source,"1","1000",dir.toString());
                    request(in,out,true,"--layer",source,"1",dir.toString());
                    request(in,out,true,"--text",source,"1","1",dir.resolve("text.txt").toString());
                    request(in,out,true,"--outline",source,dir.resolve("outline.txt").toString());
                }else for(String ext:List.of("xls","xlsx")){
                    request(in,out,false,root.resolve("sample."+ext).toString(),dir.resolve(ext+".json").toString());
                }
                if(File.separatorChar=='\\'){
                    new ProcessBuilder("powershell.exe","-NoProfile","-Command",
                        "Write-Output ('"+mode+" peak MiB: ' + [math]::Round((Get-Process -Id "+p.pid()+").PeakWorkingSet64 / 1MB, 1))")
                        .inheritIO().start().waitFor();
                }
            }
            if(!p.waitFor(30,TimeUnit.SECONDS)||p.exitValue()!=0)throw new IOException("Worker failed");
        } finally { if(p.isAlive())p.destroyForcibly(); }
    }

    private static void request(DataInputStream in,DataOutputStream out,boolean pdf,String... values)throws IOException{
        if(pdf)out.writeInt(values.length);
        for(String value:values)out.writeUTF(value);
        out.flush();
        boolean ok=in.readBoolean();
        String result=in.readUTF();
        if(!ok)throw new IOException(result);
    }
}
