package workspace;

import java.awt.image.BufferedImage;
import java.lang.reflect.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import javax.imageio.ImageIO;

/** Optional PDFBox 3 API isolated in a memory/time bounded child JVM. The engine is bundled in the source distribution. */
public final class PdfBoxWorker {
    private static String password;
    private static boolean server;
    private static org.apache.pdfbox.pdmodel.PDDocument cached;
    private static Path cachedPath;
    private static long cachedSize;
    private static java.nio.file.attribute.FileTime cachedModified;
    private static org.apache.pdfbox.pdmodel.PDDocument load(Path source)throws Exception {
        Path real=source.toRealPath();long size=Files.size(real);var modified=Files.getLastModifiedTime(real);
        if(server&&cached!=null){if(real.equals(cachedPath)&&size==cachedSize&&modified.equals(cachedModified))return cached;closeCached();}
        try{var doc=org.apache.pdfbox.Loader.loadPDF(real.toFile(),password);if(server&&password.isEmpty()&&!doc.isEncrypted()&&size<=32L*1024*1024){cached=doc;cachedPath=real;cachedSize=size;cachedModified=modified;}return doc;}
        catch(org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException e){throw new java.io.IOException("PW_PDF_PASSWORD_REQUIRED");}
    }
    private static void release(Object document)throws Exception{if(document!=cached)((AutoCloseable)document).close();}
    private static void closeCached()throws java.io.IOException{var doc=cached;cached=null;cachedPath=null;if(doc!=null)doc.close();}
    public static void main(String[] args)throws Exception {
        if(args.length==1&&args[0].equals("--server")){server=true;try{serve();}finally{closeCached();}return;}
        byte[] secret=System.in.readNBytes(4097);if(secret.length>4096)throw new java.io.IOException("Invalid password length");password=new String(secret,StandardCharsets.UTF_8);java.util.Arrays.fill(secret,(byte)0);
        String result=execute(args);if(!result.isEmpty())System.out.println(result);
    }
    private static String execute(String[] args)throws Exception {
        if(args.length==3&&args[0].equals("--warmup")){
            try(var doc=new org.apache.pdfbox.pdmodel.PDDocument()){
                var page=new org.apache.pdfbox.pdmodel.PDPage();doc.addPage(page);
                try(var content=new org.apache.pdfbox.pdmodel.PDPageContentStream(doc,page)){
                    content.beginText();content.setFont(new org.apache.pdfbox.pdmodel.font.PDType1Font(org.apache.pdfbox.pdmodel.font.Standard14Fonts.FontName.HELVETICA),12);content.newLineAtOffset(25,700);content.showText("Orbita");content.endText();
                }
                var image=new org.apache.pdfbox.rendering.PDFRenderer(doc).renderImage(0,.5f);try{ImageIO.write(image,"png",java.io.OutputStream.nullOutputStream());}finally{image.flush();}new org.apache.pdfbox.text.PDFTextStripper().getText(doc);
            }return "";
        }
        if(args.length==3&&args[0].equals("--outline")){outline(Path.of(args[1]),Path.of(args[2]));return "";}
        if(args.length==5&&args[0].equals("--text")){extractRange(Path.of(args[1]),Integer.parseInt(args[2]),Integer.parseInt(args[3]),Path.of(args[4]));return "";}
        if(args.length==4&&args[0].equals("--layer")){
            var doc=load(Path.of(args[1]));try{int page=Integer.parseInt(args[2]);checkPage(doc,page);writeLayer(doc,page,Path.of(args[3]));return "";}finally{release(doc);}
        }
        boolean raster=args.length==5&&args[0].equals("--raster");int offset=raster?1:0;
        if(args.length-offset!=4)throw new IllegalArgumentException();
        Path source=Path.of(args[offset]),out=Path.of(args[offset+3]);int page=Integer.parseInt(args[offset+1]),pixels=Integer.parseInt(args[offset+2]);
        var doc=load(source);
        try{
            int count=checkPage(doc,page);var box=doc.getPage(page-1).getCropBox();float w=box.getWidth(),h=box.getHeight();
            if(!Float.isFinite(w)||!Float.isFinite(h)||Math.min(w,h)<=0||pixels<400||pixels>2600)throw new IllegalArgumentException("Invalid page size");
            var renderer=new org.apache.pdfbox.rendering.PDFRenderer(doc);renderer.setSubsamplingAllowed(true);
            BufferedImage image=renderer.renderImage(page-1,pixels/Math.max(w,h));
            try{writePreview(image,out.resolve("page.png"));}finally{image.flush();}
            if(!raster)writeLayer(doc,page,out);
            return "JW_PAGES="+count;
        }finally{release(doc);}
    }
    // Lossless PNG. Spend less CPU compressing the temporary file between local JVMs.
    private static void writePreview(BufferedImage image,Path target)throws java.io.IOException{
        var encoders=ImageIO.getImageWritersByFormatName("png");
        if(!encoders.hasNext())throw new java.io.IOException("PNG encoder unavailable");
        var encoder=encoders.next();
        try(var output=ImageIO.createImageOutputStream(target.toFile())){
            encoder.setOutput(output);
            var options=encoder.getDefaultWriteParam();
            if(options.canWriteCompressed()){
                options.setCompressionMode(javax.imageio.ImageWriteParam.MODE_EXPLICIT);
                options.setCompressionQuality(.9f);
            }
            encoder.write(null,new javax.imageio.IIOImage(image,null,null),options);
        }finally{encoder.dispose();}
    }
    private static int checkPage(org.apache.pdfbox.pdmodel.PDDocument doc,int page){int count=doc.getNumberOfPages();if(page<1||page>count)throw new IllegalArgumentException("Page out of range");return count;}
    /** Text and geometry are collected during the same text traversal. */
    private static void writeLayer(org.apache.pdfbox.pdmodel.PDDocument doc,int page,Path out)throws java.io.IOException{
        if(!doc.getCurrentAccessPermission().canExtractContent())return;
        var p=doc.getPage(page-1);var crop=p.getCropBox();String text;
        if(Math.floorMod(p.getRotation(),360)!=0||crop.getLowerLeftX()!=0||crop.getLowerLeftY()!=0){var stripper=new org.apache.pdfbox.text.PDFTextStripper();stripper.setStartPage(page);stripper.setEndPage(page);text=stripper.getText(doc);}
        else try(var writer=new java.io.DataOutputStream(new java.io.BufferedOutputStream(Files.newOutputStream(out.resolve("glyphs.bin"))))){
            var stripper=new org.apache.pdfbox.text.PDFTextStripper(){int count;
                @Override protected void writeString(String text,java.util.List<org.apache.pdfbox.text.TextPosition> positions)throws java.io.IOException{
                    super.writeString(text,positions);
                    for(var pos:positions){if(++count>30000)break;if(pos.getDir()!=0)continue;String chars=pos.getUnicode();if(chars==null||chars.isEmpty())continue;
                        double x=pos.getX()/crop.getWidth(),y=(pos.getY()-pos.getHeight())/crop.getHeight(),w=pos.getWidth()/crop.getWidth(),h=pos.getHeight()/crop.getHeight();
                        if(x<0||y<0||x+w>1.02||y+h>1.02||w<=0||h<=0)continue;
                        writer.writeDouble(x);writer.writeDouble(y);writer.writeDouble(w);writer.writeDouble(h);
                        writer.writeUTF(chars);
                    }
                }
            };stripper.setSortByPosition(true);stripper.setStartPage(page);stripper.setEndPage(page);text=stripper.getText(doc);
        }
        Files.writeString(out.resolve("page.txt"),text.substring(0,Math.min(text.length(),512*1024)),StandardCharsets.UTF_8);
    }
    /** Bounded local command protocol. The parent owns timeouts and temporary files. */
    private static void serve()throws Exception{
        var in=new java.io.DataInputStream(new java.io.BufferedInputStream(System.in));var out=new java.io.DataOutputStream(new java.io.BufferedOutputStream(System.out));System.setOut(new java.io.PrintStream(java.io.OutputStream.nullOutputStream()));password="";
        for(int request=0;request<48;request++){int count;try{count=in.readInt();}catch(java.io.EOFException e){return;}if(count<3||count>5)return;String[] args=new String[count];for(int i=0;i<count;i++)args[i]=in.readUTF();try{String result=execute(args);out.writeBoolean(true);out.writeUTF(result);}catch(Exception e){String msg=java.util.Objects.toString(e.getMessage(),e.getClass().getSimpleName());out.writeBoolean(false);out.writeUTF(msg.substring(0,Math.min(4096,msg.length())));}finally{password="";}out.flush();}
    }
    private static void outline(Path source,Path out)throws Exception {
        Class<?> type=Class.forName("org.apache.pdfbox.pdmodel.PDDocument");
        Object document=load(source);
        try(var writer=Files.newBufferedWriter(out,StandardCharsets.UTF_8)){
            Object catalog=type.getMethod("getDocumentCatalog").invoke(document);
            Object tree=catalog.getClass().getMethod("getDocumentOutline").invoke(catalog);
            if(tree==null)return;
            Object pages=type.getMethod("getPages").invoke(document);
            Class<?> page=Class.forName("org.apache.pdfbox.pdmodel.PDPage");
            java.util.Set<Object> seen=java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
            writeOutline(tree.getClass().getMethod("getFirstChild").invoke(tree),document,type,pages,page,writer,0,seen,new int[]{0});
        }finally{release(document);}
    }
    private static void writeOutline(Object item,Object doc,Class<?> type,Object pages,Class<?> page,java.io.BufferedWriter writer,int depth,java.util.Set<Object> seen,int[] count)throws Exception{
        while(item!=null&&depth<32&&count[0]++<2000&&seen.add(item)){
            Class<?> c=item.getClass();String title=java.util.Objects.toString(c.getMethod("getTitle").invoke(item),"");Object target=c.getMethod("findDestinationPage",type).invoke(item,doc);
            if(target!=null){int index=(int)pages.getClass().getMethod("indexOf",page).invoke(pages,target);if(index>=0){writer.write(depth+"\t"+(index+1)+"\t"+java.util.Base64.getEncoder().encodeToString(title.substring(0,Math.min(title.length(),1024)).getBytes(StandardCharsets.UTF_8)));writer.newLine();}}
            writeOutline(c.getMethod("getFirstChild").invoke(item),doc,type,pages,page,writer,depth+1,seen,count);
            item=c.getMethod("getNextSibling").invoke(item);
        }
    }
    private static void extractRange(Path source,int first,int last,Path out)throws Exception {
        Class<?> docClass=Class.forName("org.apache.pdfbox.pdmodel.PDDocument");
        Object doc=load(source);
        try{int count=(int)docClass.getMethod("getNumberOfPages").invoke(doc);if(first<1||last>count||last<first||last-first>=24)throw new IllegalArgumentException("Page range");
            Object permissions=docClass.getMethod("getCurrentAccessPermission").invoke(doc);
            if(!(boolean)permissions.getClass().getMethod("canExtractContent").invoke(permissions))throw new java.io.IOException("Text extraction prohibited");
            Class<?> stripper=Class.forName("org.apache.pdfbox.text.PDFTextStripper");Object t=stripper.getConstructor().newInstance();
            try(var writer=Files.newBufferedWriter(out,StandardCharsets.UTF_8)){long total=0;for(int page=first;page<=last;page++){
                stripper.getMethod("setStartPage",int.class).invoke(t,page);stripper.getMethod("setEndPage",int.class).invoke(t,page);
                String text=(String)stripper.getMethod("getText",docClass).invoke(t,doc);total+=text.length();if(total>4*1024*1024)throw new java.io.IOException("Text limit");writer.write(text.replace('\f',' '));writer.write('\f');
            }}
        }finally{release(doc);}
    }
}
