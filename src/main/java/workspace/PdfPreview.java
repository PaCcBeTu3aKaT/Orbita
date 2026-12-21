package workspace;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;

/** Read-only PDF page rendering. Local PDFBox 3 when supplied, otherwise Poppler. */
final class PdfPreview {
    record Glyph(double x,double y,double w,double h,String text){}
    record Stamp(Path path,long size,java.nio.file.attribute.FileTime modified){}
    record Page(byte[] png,int count,int number,String text,List<Glyph> glyphs,boolean textReady,Stamp stamp){Page{glyphs=List.copyOf(glyphs);}Page(byte[] png,int count,int number,String text,List<Glyph> glyphs){this(png,count,number,text,glyphs,true,null);}Page(byte[] png,int count,int number,String text){this(png,count,number,text,List.of());}Page(byte[] png,int count,int number){this(png,count,number,"");}}
    static final class PasswordRequired extends IOException {PasswordRequired(){super("PDF защищён паролем");}}
    private static String worker(List<String> cmd,int timeout,Path monitored,long limit,String password)throws IOException{
        byte[] bytes=password.getBytes(StandardCharsets.UTF_8);if(bytes.length>4096)throw new IOException("Слишком длинный пароль");try{if(password.isEmpty()){int pos=cmd.indexOf("workspace.PdfBoxWorker");if(pos>=0)return PreviewEngine.pdf(cmd.subList(pos+1,cmd.size()),timeout,monitored,limit);}return PreviewProcess.run(cmd,timeout,null,monitored,limit,bytes);}catch(IOException e){if(e.getMessage().contains("PW_PDF_PASSWORD_REQUIRED"))throw new PasswordRequired();throw e;}finally{Arrays.fill(bytes,(byte)0);}
    }
    private record Key(Path path,long size,java.nio.file.attribute.FileTime modified,int page,int pixels,boolean raster){}
    private static final Map<Key,Page> CACHE=new LinkedHashMap<>(16,.75f,true);
    private static long weight(Page p){return p.png().length+p.text().length()*2L+p.glyphs().size()*128L;}
    private static long cacheBytes,cacheEpoch;
    static long cacheBytes(){synchronized(CACHE){return cacheBytes;}}
    static void clearCache(){synchronized(CACHE){CACHE.clear();cacheBytes=0;cacheEpoch++;}}
    static void trimCache(){synchronized(CACHE){while(CACHE.size()>24||cacheBytes>PerformancePolicy.mode().pdfBytes){var iterator=CACHE.entrySet().iterator();var item=iterator.next().getValue();cacheBytes-=weight(item);iterator.remove();}}}
    static boolean pdfBoxAvailable(){try{Class.forName("org.apache.pdfbox.Loader",false,PdfPreview.class.getClassLoader());return true;}catch(ClassNotFoundException|LinkageError e){return false;}}
    static Page read(Path path,int page)throws IOException{return read(path,page,1400);}
    static Page read(Path path,int page,int pixels)throws IOException{return read(path,page,pixels,"");}
    static Page read(Path path,int page,int pixels,String password)throws IOException{return readInternal(path,page,pixels,password,false);}
    static Page raster(Path path,int page,int pixels,String password)throws IOException{return readInternal(path,page,pixels,password,pdfBoxAvailable());}
    private static Page readInternal(Path path,int page,int pixels,String password,boolean raster)throws IOException{
        path=path.toAbsolutePath().normalize();
        if(!Files.isRegularFile(path)||Files.size(path)>100L*1024*1024)throw new IOException("PDF недоступен или больше 100 МБ");
        if(page<1||pixels<400||pixels>2600)throw new IOException("Недопустимый размер или номер страницы");
        Key key=new Key(path.toRealPath(),Files.size(path),Files.getLastModifiedTime(path),page,pixels,raster);long epoch;
        synchronized(CACHE){epoch=cacheEpoch;if(password.isEmpty()){Page cached=raster?CACHE.get(new Key(key.path(),key.size(),key.modified(),page,pixels,false)):null;if(cached==null)cached=CACHE.get(key);if(cached!=null)return cached;}}
        Path dir=Files.createTempDirectory("jw-pdf-");
        try{
            int count;String text="";Path png=dir.resolve("page.png"),txt=dir.resolve("page.txt");
            if(pdfBoxAvailable()){
                String java=Path.of(System.getProperty("java.home"),"bin",System.getProperty("os.name").startsWith("Windows")?"java.exe":"java").toString();
                List<String> cmd=new ArrayList<>(List.of(java,"-Xmx384m","-Djava.awt.headless=true","-cp",System.getProperty("java.class.path"),"workspace.PdfBoxWorker"));if(raster)cmd.add("--raster");cmd.addAll(List.of(path.toString(),Integer.toString(page),Integer.toString(pixels),dir.toString()));String log=worker(cmd,25,png,24L*1024*1024,password);
                count=count(log,"(?m)^JW_PAGES=(\\d+)\\s*$");
            }else{
                try{
                    String info=PreviewProcess.run(List.of(poppler("pdfinfo"),path.toString()),12,null);count=count(info,"(?m)^Pages:\\s*(\\d+)\\s*$");
                    if(page>count)throw new IOException("Страница вне диапазона");
                    PreviewProcess.run(List.of(poppler("pdftoppm"),"-f",String.valueOf(page),"-l",String.valueOf(page),"-scale-to",String.valueOf(pixels),"-png","-singlefile",path.toString(),dir.resolve("page").toString()),18,null);
                    try{PreviewProcess.run(List.of(poppler("pdftotext"),"-f",String.valueOf(page),"-l",String.valueOf(page),"-layout","-enc","UTF-8",path.toString(),txt.toString()),12,null);}catch(IOException ignored){/* Image preview remains usable. */}
                }catch(IOException e){throw new IOException("PDF: "+e.getMessage()+". Установите Poppler (JW_POPPLER_HOME) или добавьте PDFBox 3 в libs.",e);}
            }
            if(!Files.isRegularFile(png)||Files.size(png)>24L*1024*1024)throw new IOException("Страница недоступна или слишком большая");
            Layer layer=readLayer(dir);
            if(!Files.isRegularFile(path)||!path.toRealPath().equals(key.path())||Files.size(path)!=key.size()||!Files.getLastModifiedTime(path).equals(key.modified()))throw new IOException("PDF изменился во время просмотра");
            Page result=new Page(Files.readAllBytes(png),count,page,layer.text(),layer.glyphs(),!raster,new Stamp(key.path(),key.size(),key.modified()));
            if(password.isEmpty()&&layer.glyphs().size()<=10000&&result.png().length<=8*1024*1024&&Files.size(path)==key.size()&&Files.getLastModifiedTime(path).equals(key.modified()))synchronized(CACHE){if(cacheEpoch==epoch){Page old=CACHE.put(key,result);if(old!=null)cacheBytes-=weight(old);cacheBytes+=weight(result);trimCache();}}
            return result;
        }finally{PreviewProcess.removeTree(dir);}
    }
    private record Layer(String text,List<Glyph> glyphs){}
    private static Layer readLayer(Path dir)throws IOException{
        String text="";Path txt=dir.resolve("page.txt");if(Files.isRegularFile(txt))try(var in=Files.newInputStream(txt)){text=new String(in.readNBytes(512*1024),StandardCharsets.UTF_8);}
        List<Glyph> glyphs=new ArrayList<>();
        Path geometry=dir.resolve("glyphs.bin");
        if(Files.isRegularFile(geometry)&&Files.size(geometry)<=8L*1024*1024){
            try(var in=new DataInputStream(new BufferedInputStream(Files.newInputStream(geometry)))){
                while(glyphs.size()<30000&&in.available()>0){
                    glyphs.add(new Glyph(in.readDouble(),in.readDouble(),in.readDouble(),in.readDouble(),in.readUTF()));
                }
            }
        }
        return new Layer(text,glyphs);
    }
    static Page enrich(Path path,Page image,int pixels,String password)throws IOException{
        if(image.textReady())return image;
        Stamp stamp=image.stamp();if(stamp==null||!path.toRealPath().equals(stamp.path())||Files.size(path)!=stamp.size()||!Files.getLastModifiedTime(path).equals(stamp.modified()))throw new IOException("Документ изменился, откройте его снова");
        Key key=new Key(stamp.path(),stamp.size(),stamp.modified(),image.number(),pixels,false);long epoch;
        synchronized(CACHE){epoch=cacheEpoch;if(password.isEmpty()){Page found=CACHE.get(key);if(found!=null)return found;}}
        Path dir=Files.createTempDirectory("orbita-pdf-layer-");try{
            String java=Path.of(System.getProperty("java.home"),"bin",System.getProperty("os.name").startsWith("Windows")?"java.exe":"java").toString();
            worker(List.of(java,"-Xmx384m","-Djava.awt.headless=true","-cp",System.getProperty("java.class.path"),"workspace.PdfBoxWorker","--layer",path.toString(),Integer.toString(image.number()),dir.toString()),25,dir.resolve("glyphs.bin"),8L*1024*1024,password);
            if(Files.size(path)!=stamp.size()||!Files.getLastModifiedTime(path).equals(stamp.modified()))throw new IOException("Документ изменился, откройте его снова");
            Layer layer=readLayer(dir);Page page=new Page(image.png(),image.count(),image.number(),layer.text(),layer.glyphs(),true,stamp);
            if(password.isEmpty()&&layer.glyphs().size()<=10000&&page.png().length<=8*1024*1024)synchronized(CACHE){if(epoch==cacheEpoch){Page raster=CACHE.remove(new Key(stamp.path(),stamp.size(),stamp.modified(),image.number(),pixels,true));if(raster!=null)cacheBytes-=weight(raster);Page old=CACHE.put(key,page);if(old!=null)cacheBytes-=weight(old);cacheBytes+=weight(page);trimCache();}}
            return page;
        }finally{PreviewProcess.removeTree(dir);}
    }
    record Bookmark(int level,int page,String title){}
    static List<Bookmark> bookmarks(Path source)throws IOException{return bookmarks(source,"");}
    static List<Bookmark> bookmarks(Path source,String password)throws IOException{
        if(!pdfBoxAvailable())return List.of();Path dir=Files.createTempDirectory("pw-pdf-outline-");
        try{Path out=dir.resolve("outline.txt");String java=Path.of(System.getProperty("java.home"),"bin",System.getProperty("os.name").startsWith("Windows")?"java.exe":"java").toString();
            worker(List.of(java,"-Xmx384m","-Djava.awt.headless=true","-cp",System.getProperty("java.class.path"),"workspace.PdfBoxWorker","--outline",source.toString(),out.toString()),25,out,8*1024*1024,password);
            List<Bookmark> result=new ArrayList<>();for(String line:Files.readAllLines(out)){String[] parts=line.split("\t",3);if(parts.length==3)result.add(new Bookmark(Integer.parseInt(parts[0]),Integer.parseInt(parts[1]),new String(Base64.getDecoder().decode(parts[2]),StandardCharsets.UTF_8)));}return result;
        }finally{PreviewProcess.removeTree(dir);}
    }
    record Match(int page,String excerpt) {}
    record SearchResult(List<Match> matches,boolean limited) { SearchResult{matches=List.copyOf(matches);} }
    static SearchResult findPages(Path path,int count,String query,java.util.function.IntConsumer progress)throws IOException{return findPages(path,count,query,progress,"");}
    static SearchResult findPages(Path path,int count,String query,java.util.function.IntConsumer progress,String password)throws IOException {
        path=path.toAbsolutePath().normalize();if(!Files.isRegularFile(path)||Files.size(path)>100L*1024*1024)throw new IOException("PDF недоступен или больше 100 МБ");
        if(query==null||query.isBlank()||query.length()>500||count<1||count>100000)throw new IOException("Недопустимый поисковый запрос");
        Pattern pattern=Pattern.compile(Pattern.quote(query),Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE);
        Path dir=Files.createTempDirectory("pw-pdf-search-");List<Match> matches=new ArrayList<>();
        try{Path text=dir.resolve("search.txt");for(int first=1;first<=count;first+=24){
            if(Thread.currentThread().isInterrupted())throw new IOException("Поиск отменён");
            int last=Math.min(count,first+23);Files.deleteIfExists(text);
            if(pdfBoxAvailable()){
                String java=Path.of(System.getProperty("java.home"),"bin",System.getProperty("os.name").startsWith("Windows")?"java.exe":"java").toString();
                worker(List.of(java,"-Xmx384m","-Djava.awt.headless=true","-cp",System.getProperty("java.class.path"),"workspace.PdfBoxWorker","--text",path.toString(),Integer.toString(first),Integer.toString(last),text.toString()),30,text,12*1024*1024,password);
            }else PreviewProcess.run(List.of(poppler("pdftotext"),"-f",String.valueOf(first),"-l",String.valueOf(last),"-layout","-enc","UTF-8",path.toString(),text.toString()),30,null,text,12*1024*1024);
            String[] pages=Files.readString(text,StandardCharsets.UTF_8).split("\\f",-1);
            // pdftotext and the PDFBox worker terminate each page with a form feed.
            if(pages.length<last-first+2)throw new IOException("Не удалось определить границы страниц текста");
            for(int index=0;index<=last-first;index++){Matcher m=pattern.matcher(pages[index]);if(m.find()){
                String excerpt=pages[index].substring(Math.max(0,m.start()-38),Math.min(pages[index].length(),m.end()+64)).replaceAll("\\s+"," ").strip();
                matches.add(new Match(first+index,excerpt));if(matches.size()>=1000)return new SearchResult(matches,true);
            }}progress.accept(last);
        }return new SearchResult(matches,false);}finally{PreviewProcess.removeTree(dir);}
    }
    private static String poppler(String name){return PreviewProcess.command("JW_POPPLER_HOME",name);}
    private static int count(String log,String pattern)throws IOException{Matcher m=Pattern.compile(pattern).matcher(log);if(!m.find())throw new IOException("Не удалось определить число страниц PDF");int n=Integer.parseInt(m.group(1));if(n<1||n>100000)throw new IOException("Недопустимое число страниц PDF");return n;}
}
