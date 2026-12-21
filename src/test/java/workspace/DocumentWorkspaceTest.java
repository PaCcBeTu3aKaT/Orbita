package workspace;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;
import java.io.*;
import java.nio.file.*;
import java.nio.charset.*;
import java.util.*;
import java.util.zip.*;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;

class DocumentWorkspaceTest {
    @TempDir Path temp;
    private Path zip(String name,Map<String,byte[]> entries)throws IOException{Path p=temp.resolve(name);try(var out=new ZipOutputStream(Files.newOutputStream(p))){for(var e:entries.entrySet()){out.putNextEntry(new ZipEntry(e.getKey()));out.write(e.getValue());out.closeEntry();}}return p;}
    private static byte[] b(String text){return text.getBytes(StandardCharsets.UTF_8);}
    private static byte[] png()throws IOException{BufferedImage image=new BufferedImage(12,9,BufferedImage.TYPE_INT_RGB);var out=new ByteArrayOutputStream();ImageIO.write(image,"png",out);return out.toByteArray();}
    @Test void selectedZipExtractionDoesNotCopyOtherEntries()throws Exception{new WorkspaceStore(temp);Path p=zip("sample.zip",Map.of("a.txt",b("one"),"nested/",b(""),"nested/b.txt",b("two"),"other.txt",b("three")));var data=ArchivePreview.read(p);assertEquals(4,data.entries().size());Path result=ArchivePreview.unpack(temp,p,List.of("a.txt","nested/"));assertEquals("one",Files.readString(result.resolve("a.txt")));assertEquals("two",Files.readString(result.resolve("nested/b.txt")));assertFalse(Files.exists(result.resolve("other.txt")));assertTrue(Files.exists(p));}
    @Test void selectedZipRejectsTraversalAndMissingEntries()throws Exception{new WorkspaceStore(temp);Path p=zip("bad.zip",Map.of("../escape.txt",b("bad"),"ok.txt",b("safe")));assertThrows(IOException.class,()->ArchivePreview.unpack(temp,p,List.of("../escape.txt")));assertThrows(IOException.class,()->ArchivePreview.unpack(temp,p,List.of("missing.txt")));assertEquals("safe",Files.readString(ArchivePreview.unpack(temp,p,List.of("ok.txt")).resolve("ok.txt")));}
    @Test void svgDataOnlyAndViewBox()throws Exception{Path p=Files.writeString(temp.resolve("drawing.svg"),"<svg xmlns='http://www.w3.org/2000/svg' viewBox='10 20 100 80'><rect x='10' y='20' width='100' height='80' fill='#abcdef'/><script>alert(1)</script><image href='https://invalid.local/x.png'/><g transform='translate(10 20)'><path d='M0 0L20 20' stroke='black'/></g></svg>");var v=SvgPreview.read(p);assertEquals(100,v.width());assertEquals(80,v.height());assertEquals(2,v.omitted());assertEquals(2,v.root().children().size());Files.writeString(p,"<!DOCTYPE svg [<!ENTITY x SYSTEM 'file:///etc/passwd'>]><svg xmlns='http://www.w3.org/2000/svg'>&x;</svg>");assertThrows(IOException.class,()->SvgPreview.read(p));}
    @Test void imageMetadataAndEncodings()throws Exception{Path image=Files.write(temp.resolve("image.png"),png());var v=ImagePreviewData.read(image);assertEquals(12,v.width());assertEquals(9,v.height());byte[] cp="Привет, міръ".getBytes(Charset.forName("windows-1251"));assertEquals("windows-1251",TextPreviewView.detect(cp));assertEquals("Привет, міръ",TextPreviewView.decode(cp,"windows-1251"));assertEquals("UTF-8",TextPreviewView.detect(b("Ѣ ѣ")));assertEquals("UTF-16LE",TextPreviewView.detect(new byte[]{(byte)255,(byte)254,65,0}));}
    @Test void sheetFormattingAndGeometry()throws Exception{Path p=zip("sheet.xlsx",Map.of("xl/workbook.xml",b("<workbook xmlns:r='http://schemas.openxmlformats.org/officeDocument/2006/relationships'><sheets><sheet name='Лист' r:id='r1'/></sheets></workbook>"),"xl/_rels/workbook.xml.rels",b("<Relationships><Relationship Id='r1' Target='worksheets/sheet1.xml'/></Relationships>"),"xl/styles.xml",b("<styleSheet><fonts><font><b/><color rgb='FFFF0000'/><sz val='12'/></font></fonts><fills><fill><patternFill patternType='solid'><fgColor rgb='FF00FF00'/></patternFill></fill></fills><cellXfs><xf numFmtId='10' fontId='0' fillId='0'><alignment horizontal='center'/></xf></cellXfs></styleSheet>"),"xl/worksheets/sheet1.xml",b("<worksheet><sheetViews><sheetView><pane xSplit='1' ySplit='2' state='frozen'/></sheetView></sheetViews><cols><col min='1' max='1' width='24'/><col min='2' max='2' width='8' hidden='1'/></cols><sheetData><row r='1' ht='30'><c r='A1' s='0'><v>0.25</v></c><c r='B1'><v>2</v></c></row><row r='2' hidden='1'><c r='A2'><v>1</v></c></row></sheetData><mergeCells><mergeCell ref='A3:B3'/></mergeCells></worksheet>")));var sheet=((OfficePreview.Workbook)OfficePreview.read(p,".xlsx")).sheets().getFirst();var l=sheet.layout();assertTrue(l.widths().get(0)>160);assertEquals(40,l.heights().get(0));assertTrue(l.hiddenColumns().contains(1));assertTrue(l.hiddenRows().contains(1));assertEquals(2,l.frozenRows());assertEquals(1,l.frozenColumns());assertEquals(List.of("A3:B3"),l.merged());var style=l.styles().get("A1");assertTrue(style.bold());assertEquals("#FF0000",style.color());assertEquals("#00FF00",style.fill());assertEquals("25.00%",SheetLayout.format(sheet.rows().getFirst().getFirst(),style,false));assertEquals("01.01.1900",SheetLayout.format("1",new SheetLayout.Style(false,false,null,null,"","dd.mm.yyyy",11),false));}
    @Test void wordEmbeddedImageAndFormatting()throws Exception{Path p=zip("word.docx",Map.of("word/document.xml",b("<w:document xmlns:w='http://schemas.openxmlformats.org/wordprocessingml/2006/main' xmlns:a='http://schemas.openxmlformats.org/drawingml/2006/main' xmlns:r='http://schemas.openxmlformats.org/officeDocument/2006/relationships'><w:body><w:p><w:pPr><w:jc w:val='center'/></w:pPr><w:r><w:rPr><w:b/><w:u w:val='single'/><w:color w:val='123456'/><w:sz w:val='24'/></w:rPr><w:t>Отчёт</w:t></w:r><w:r><a:blip r:embed='r1'/></w:r></w:p></w:body></w:document>"),"word/_rels/document.xml.rels",b("<Relationships><Relationship Id='r1' Target='media/image.png'/></Relationships>"),"word/media/image.png",png()));var w=(OfficePreview.Word)OfficePreview.read(p,".docx");var block=w.blocks().getFirst();assertEquals("center",block.alignment());assertTrue(block.runs().getFirst().underline());assertEquals("#123456",block.runs().getFirst().color());assertEquals(12,block.runs().getFirst().points());assertNotNull(block.runs().getLast().image());assertNotSame(w,OfficePreview.read(p,".docx"));}
    @Test void slidePictureAndBackgroundAndNotes()throws Exception{Path p=zip("deck.pptx",Map.of("ppt/presentation.xml",b("<p:presentation xmlns:p='http://schemas.openxmlformats.org/presentationml/2006/main' xmlns:r='http://schemas.openxmlformats.org/officeDocument/2006/relationships'><p:sldIdLst><p:sldId r:id='r1'/></p:sldIdLst><p:sldSz cx='9144000' cy='5143500'/></p:presentation>"),"ppt/_rels/presentation.xml.rels",b("<Relationships><Relationship Id='r1' Target='slides/slide1.xml'/></Relationships>"),"ppt/slides/slide1.xml",b("<p:sld xmlns:p='http://schemas.openxmlformats.org/presentationml/2006/main' xmlns:a='http://schemas.openxmlformats.org/drawingml/2006/main' xmlns:r='http://schemas.openxmlformats.org/officeDocument/2006/relationships'><p:cSld><p:bg><p:bgPr><a:solidFill><a:srgbClr val='ABCDEF'/></a:solidFill></p:bgPr></p:bg><p:spTree><p:pic><p:blipFill><a:blip r:embed='rImg'/></p:blipFill><p:spPr><a:xfrm><a:off x='914400' y='514350'/><a:ext cx='4572000' cy='2571750'/></a:xfrm></p:spPr></p:pic></p:spTree></p:cSld></p:sld>"),"ppt/slides/_rels/slide1.xml.rels",b("<Relationships><Relationship Id='rImg' Target='../media/img.png'/><Relationship Id='rNotes' Target='../notesSlides/notesSlide1.xml'/></Relationships>"),"ppt/media/img.png",png(),"ppt/notesSlides/notesSlide1.xml",b("<p:notes xmlns:p='http://schemas.openxmlformats.org/presentationml/2006/main' xmlns:a='http://schemas.openxmlformats.org/drawingml/2006/main'><a:t>Заметка</a:t></p:notes>")));var d=(OfficePreview.Deck)OfficePreview.read(p,".pptx");assertEquals("#ABCDEF",d.slides().getFirst().background());assertNotNull(d.slides().getFirst().shapes().getFirst().image());assertEquals("Заметка",d.slides().getFirst().notes());}
    @Test void exactModeRejectsMacrosAndExternalRelationships()throws Exception{Path macro=zip("macro.docx",Map.of("word/vbaProject.bin",b("not a macro")));assertThrows(IOException.class,()->OfficeRender.inspect(macro));Path ext=zip("remote.docx",Map.of("word/_rels/document.xml.rels",b("<Relationships><Relationship TargetMode='External' Target='https://invalid.local/a'/></Relationships>")));assertThrows(IOException.class,()->OfficeRender.inspect(ext));}

    @Test void wordCacheValidatesBytesAndClearsOnDemand()throws Exception{
        String xml="<w:document xmlns:w='urn:test'><w:body><w:p><w:r><w:t>abc</w:t></w:r></w:p></w:body></w:document>";
        Path path=zip("simple.docx",Map.of("word/document.xml",b(xml)));
        try{
            var first=OfficePreview.read(path,".docx");
            assertSame(first,OfficePreview.read(path,".docx"));
            OfficePreview.clearWordCache();
            assertNotSame(first,OfficePreview.read(path,".docx"));
            var time=Files.getLastModifiedTime(path);
            Files.write(path,new byte[Math.toIntExact(Files.size(path))]);
            Files.setLastModifiedTime(path,time);
            assertThrows(IOException.class,()->OfficePreview.read(path,".docx"));
        }finally{OfficePreview.clearWordCache();}
    }

    @Test void repeatedStylesSurviveTransferAcrossSheets()throws Exception{
        var bold=new SheetLayout.Style(true,false,null,null,"left","General",12);
        var italic=new SheetLayout.Style(false,true,null,null,"right","0.00",10);
        var layout=new SheetLayout(Map.of(),Map.of(),Set.of(),Set.of(),
                Map.of("A1",bold,"B1",italic,"C1",bold),List.of(),0,0,false);
        var sheet=new OfficePreview.Sheet("Data",List.of(List.of("a","2","c")),false,Map.of(),Set.of(),layout);
        var book=new OfficePreview.Workbook(List.of(sheet,sheet),"Apache POI");
        var mapper=PoiSpreadsheetWorker.mapper();
        var copy=mapper.readValue(mapper.writeValueAsBytes(book),OfficePreview.Workbook.class);
        assertEquals(book,copy);
        assertSame(copy.sheets().getFirst().layout().styles().get("A1"),
                   copy.sheets().getLast().layout().styles().get("C1"));
    }
}
