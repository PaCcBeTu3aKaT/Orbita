package workspace;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.lang.reflect.*;
import java.math.BigDecimal;
import java.nio.file.*;
import java.util.*;

/** Adapter for POI's public spreadsheet API (HSSF/XSSF). No writes, macros or external workbook loading. */
public final class PoiSpreadsheetWorker {
    @com.fasterxml.jackson.annotation.JsonIdentityInfo(
        generator=com.fasterxml.jackson.annotation.ObjectIdGenerators.IntSequenceGenerator.class,property="@style")
    private interface SharedStyle {}
    static ObjectMapper mapper(){
        return new ObjectMapper().addMixIn(SheetLayout.Style.class,SharedStyle.class);
    }
    private static final ObjectMapper JSON=mapper();
    private static final String P="org.apache.poi.ss.usermodel.";
    // The worker serves one request at a time. Cache only the fixed POI API signatures.
    private record Signature(String type,String method,List<Class<?>> parameters) {}
    private static final Map<Signature,Method> METHODS=new HashMap<>();
    private static Object call(String type,Object target,String method,Class<?>[] sig,Object... args)throws ReflectiveOperationException{
        var key=new Signature(type,method,List.of(sig));
        Method resolved=METHODS.get(key);
        if(resolved==null){
            resolved=Class.forName(P+type).getMethod(method,sig);
            METHODS.put(key,resolved);
        }
        return resolved.invoke(target,args);
    }
    private static Object get(String type,Object target,String method)throws ReflectiveOperationException{return call(type,target,method,new Class<?>[0]);}
    private static Object at(String type,Object target,String method,int index)throws ReflectiveOperationException{return call(type,target,method,new Class<?>[]{int.class},index);}
    private static String text(Object value){return Objects.toString(value,"");}
    private static int i(Object value){return ((Number)value).intValue();}
    private static double d(Object value){return ((Number)value).doubleValue();}
    private static String clipped(String value){return value.substring(0,Math.min(1500,value.length()));}
    public static void main(String[] args)throws Exception{
        if(args.length==1&&args[0].equals("--server")){
            var in=new java.io.DataInputStream(new java.io.BufferedInputStream(System.in));var out=new java.io.DataOutputStream(new java.io.BufferedOutputStream(System.out));
            System.setOut(new java.io.PrintStream(java.io.OutputStream.nullOutputStream()));
            for(int request=0;request<24;request++){
                String source;try{source=in.readUTF();}catch(java.io.EOFException e){return;}String destination=in.readUTF();
                try{read(new String[]{source,destination});out.writeBoolean(true);out.writeUTF("");}
                catch(Exception e){if(Boolean.getBoolean("orbita.preview.diagnostics"))e.printStackTrace(System.err);String msg=Objects.toString(e.getMessage(),e.getClass().getSimpleName());out.writeBoolean(false);out.writeUTF(msg.substring(0,Math.min(4096,msg.length())));}out.flush();
            }return;
        }read(args);
    }
    private static void read(String[] args)throws Exception{
        if(args.length!=2)throw new IllegalArgumentException();Class<?> workbookFactory=Class.forName(P+"WorkbookFactory");Object book=workbookFactory.getMethod("create",java.io.File.class,String.class,boolean.class).invoke(null,Path.of(args[0]).toFile(),null,true);
        try{
            Object evaluator=null;Class<?> cellClass=Class.forName(P+"Cell");List<OfficePreview.Sheet> sheets=new ArrayList<>();int chars=0;boolean date1904=false;try{date1904=(boolean)book.getClass().getMethod("isDate1904").invoke(book);}catch(ReflectiveOperationException ignored){}
            Map<Integer,SheetLayout.Style> styleTable=new HashMap<>();
            int sheetCount=i(get("Workbook",book,"getNumberOfSheets"));for(int s=0;s<Math.min(12,sheetCount);s++){
                Object sheet=at("Workbook",book,"getSheetAt",s);int last=i(get("Sheet",sheet,"getLastRowNum"));boolean limited=last>=200||sheetCount>12;Map<Integer,Double> widths=new HashMap<>(),heights=new HashMap<>();Set<Integer> hiddenColumns=new HashSet<>(),hiddenRows=new HashSet<>();Map<String,SheetLayout.Style> styles=new HashMap<>();Map<String,String> formulas=new LinkedHashMap<>();Set<String> unresolved=new HashSet<>();List<List<String>> rows=new ArrayList<>();int maxCol=0;
                for(int r=0;r<=Math.min(last,199);r++){Object row=at("Sheet",sheet,"getRow",r);List<String> values=new ArrayList<>();if(row!=null){int cells=i(get("Row",row,"getLastCellNum"));if(cells>40)limited=true;maxCol=Math.max(maxCol,Math.min(40,cells));heights.put(r,Math.max(16,Math.min(180,d(get("Row",row,"getHeightInPoints"))*4/3)));if((boolean)get("Row",row,"getZeroHeight"))hiddenRows.add(r);
                    for(int c=0;c<Math.min(40,cells);c++){Object cell=at("Row",row,"getCell",c);String value="";if(cell!=null){String key=SheetFormulas.address(r,c),type=text(get("Cell",cell,"getCellType"));if(type.equals("FORMULA")){String f=clipped(text(get("Cell",cell,"getCellFormula")));formulas.put(key,f);try{if(f.contains("[")||f.toUpperCase(Locale.ROOT).matches(".*(WEBSERVICE|RTD|DDE|HYPERLINK)\\s*\\(.*"))throw new UnsupportedOperationException();if(evaluator==null)evaluator=get("CreationHelper",get("Workbook",book,"getCreationHelper"),"createFormulaEvaluator");Object v=call("FormulaEvaluator",evaluator,"evaluate",new Class<?>[]{cellClass},cell);if(v==null)throw new UnsupportedOperationException();value=evaluated(v);}catch(Exception|LinkageError ex){unresolved.add(key);try{value=raw(cell,text(get("Cell",cell,"getCachedFormulaResultType")));}catch(Exception ignored){value="";}if(value.isBlank())value="="+f;}}
                        else value=raw(cell,type);Object style=get("Cell",cell,"getCellStyle");if(style!=null){
                            int index=i(get("CellStyle",style,"getIndex"));
                            var shared=styleTable.get(index);
                            if(shared==null){
                                shared=style(book,style);
                                styleTable.put(index,shared);
                            }
                            styles.put(key,shared);
                        }}value=clipped(value);chars+=value.length();if(chars>2_000_000){value="";limited=true;}values.add(value);}}
                    rows.add(values);
                }
                for(int c=0;c<Math.max(8,maxCol);c++){widths.put(c,Math.max(28,Math.min(500,d(at("Sheet",sheet,"getColumnWidth",c))/256*7+5)));if((boolean)at("Sheet",sheet,"isColumnHidden",c))hiddenColumns.add(c);}
                List<String> merged=new ArrayList<>();int merges=i(get("Sheet",sheet,"getNumMergedRegions"));for(int m=0;m<Math.min(2000,merges);m++){Object range=at("Sheet",sheet,"getMergedRegion",m);merged.add(text(range.getClass().getMethod("formatAsString").invoke(range)));}
                int frozenRows=0,frozenCols=0;Object pane=get("Sheet",sheet,"getPaneInformation");if(pane!=null&&(boolean)pane.getClass().getMethod("isFreezePane").invoke(pane)){frozenRows=i(pane.getClass().getMethod("getHorizontalSplitPosition").invoke(pane));frozenCols=i(pane.getClass().getMethod("getVerticalSplitPosition").invoke(pane));}
                sheets.add(new OfficePreview.Sheet(text(get("Sheet",sheet,"getSheetName")),rows,limited,formulas,unresolved,new SheetLayout(widths,heights,hiddenColumns,hiddenRows,styles,merged,frozenRows,frozenCols,date1904)));
            }
            JSON.writeValue(Path.of(args[1]).toFile(),new OfficePreview.Workbook(sheets,"Apache POI"));
        }finally{((AutoCloseable)book).close();}
    }
    private static SheetLayout.Style style(Object book,Object cellStyle)throws ReflectiveOperationException{Object font=at("Workbook",book,"getFontAt",i(get("CellStyle",cellStyle,"getFontIndex")));String alignment=text(get("CellStyle",cellStyle,"getAlignment")).toLowerCase(Locale.ROOT);String color=rgb(font,"getXSSFColor"),fill=null;if(text(get("CellStyle",cellStyle,"getFillPattern")).equals("SOLID_FOREGROUND"))fill=rgb(cellStyle,"getFillForegroundColorColor");return new SheetLayout.Style((boolean)get("Font",font,"getBold"),(boolean)get("Font",font,"getItalic"),color,fill,alignment,text(get("CellStyle",cellStyle,"getDataFormatString")),Math.max(8,Math.min(32,d(get("Font",font,"getFontHeightInPoints")))));}
    private static String rgb(Object target,String getter){try{Object color=target.getClass().getMethod(getter).invoke(target);if(color==null)return null;String hex=text(color.getClass().getMethod("getARGBHex").invoke(color));return hex.matches("[0-9A-Fa-f]{6}|[0-9A-Fa-f]{8}")?"#"+hex.substring(hex.length()-6):null;}catch(ReflectiveOperationException ex){return null;}}
    private static String raw(Object cell,String type)throws ReflectiveOperationException{return switch(type){case "NUMERIC"->numeric(d(get("Cell",cell,"getNumericCellValue")));case "STRING"->text(get("Cell",cell,"getStringCellValue"));case "BOOLEAN"->(boolean)get("Cell",cell,"getBooleanCellValue")?"TRUE":"FALSE";case "ERROR"->error(i(get("Cell",cell,"getErrorCellValue")));default->"";};}
    private static String evaluated(Object value)throws ReflectiveOperationException{return switch(text(get("CellValue",value,"getCellType"))){case "NUMERIC"->numeric(d(get("CellValue",value,"getNumberValue")));case "STRING"->text(get("CellValue",value,"getStringValue"));case "BOOLEAN"->(boolean)get("CellValue",value,"getBooleanValue")?"TRUE":"FALSE";case "ERROR"->error(i(get("CellValue",value,"getErrorValue")));default->"";};}
    private static String numeric(double value){return Double.isFinite(value)?BigDecimal.valueOf(value).stripTrailingZeros().toPlainString():"#NUM!";}
    private static String error(int code){return switch(code){case 0->"#NULL!";case 7->"#DIV/0!";case 15->"#VALUE!";case 23->"#REF!";case 29->"#NAME?";case 36->"#NUM!";case 42->"#N/A";default->"#ERROR!";};}
}
