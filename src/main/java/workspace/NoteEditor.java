package workspace;

import jfx.incubator.scene.control.richtext.*;
import jfx.incubator.scene.control.richtext.model.*;
import javafx.scene.input.*;
import javafx.scene.Cursor;
import javafx.scene.text.Text;
import javafx.scene.text.TextFlow;
import jfx.incubator.scene.control.richtext.skin.CellContext;
import jfx.incubator.scene.control.richtext.skin.RichTextAreaSkin;
import javafx.scene.control.*;
import java.io.*;
import java.util.*;
import java.util.regex.*;

/** Native JavaFX rich text; plain text is retained for search and accessible export. */
final class NoteEditor extends RichTextArea {
    private static final Pattern LIST=Pattern.compile("^(• |☐ |☑ |[0-9]+\\. )");
    static final String MARKER_FONT="Orbita Note Markers";
    private static boolean markerFontLoaded;
    private static void loadMarkerFont()throws IOException{
        if(markerFontLoaded)return;
        try(var in=NoteEditor.class.getResourceAsStream("fonts/OrbitaNoteMarkers.ttf")){
            if(in==null||javafx.scene.text.Font.loadFont(in,14)==null)throw new IOException("Не удалось загрузить значки списка");
            markerFontLoaded=true;
        }
    }
    /** Render the real Unicode list marker using the Lucide-derived inline glyph.
        The model, editing offsets, search, undo and exported text remain Unicode. */
    private static final class NoteModel extends RichTextModel {
        boolean displayMarkers=true;
        RichParagraph raw(int i){return super.getParagraph(i);}
        @Override public RichParagraph getParagraph(int i){
            var original=raw(i);
            String plain=original.getPlainText();
            if(!displayMarkers||!(plain.startsWith("☐ ")||plain.startsWith("☑ "))||original.getSegmentCount()==0)return original;
            var first=original.getSegment(0);String text=first.getText();
            if(text==null||text.isEmpty()||text.charAt(0)!=plain.charAt(0))return original;
            var attrs=first.getStyleAttributeMap(null);
            if(attrs==null)attrs=StyleAttributeMap.EMPTY;
            var marker=attrs.combine(StyleAttributeMap.builder().setFontFamily(MARKER_FONT).setBold(false).setItalic(false).setUnderline(false).setStrikeThrough(false).build());
            var segments=new ArrayList<StyledSegment>();
            segments.add(StyledSegment.of(text.substring(0,1),marker));
            if(first.getTextLength()>1)segments.add(first.subSegment(1,first.getTextLength()));
            for(int j=1;j<original.getSegmentCount();j++)segments.add(original.getSegment(j));
            return new RichParagraph(){
                @Override public String getPlainText(){return original.getPlainText();}
                @Override public int getSegmentCount(){return segments.size();}
                @Override public StyledSegment getSegment(int j){return segments.get(j);}
                @Override public StyleAttributeMap getParagraphAttributes(){return original.getParagraphAttributes();}
            };
        }
    }
    private RichParagraph rawParagraph(int i){return ((NoteModel)getModel()).raw(i);}
    NoteEditor(String plain,String rich,Runnable changed)throws IOException{
        loadMarkerFont();setModel(new NoteModel());setWrapText(true);getStyleClass().add("markdown-rich");setId("note-text");
        if(rich!=null&&!rich.isBlank()){
            // Decode into an unattached model before publishing it to the editor.
            // A failed read must never leave a partially populated live control.
            NoteModel decoded=new NoteModel();decoded.displayMarkers=false;
            try{
                decoded.read(null,RichTextFormatHandler.DATA_FORMAT,new ByteArrayInputStream(Base64.getDecoder().decode(rich)));
            }catch(RuntimeException ex){throw new IOException("Не удалось прочитать форматированную заметку",ex);}
            decoded.displayMarkers=true;setModel(decoded);
            // Some JavaFX parser failures end a read without throwing. Never accept a
            // partially decoded document as a successful open and overwrite its source.
            String persisted=Objects.toString(plain, "").replace("\r\n", "\n").replace('\r','\n');
            String restored=getText();
            if(!sameSearchText(persisted,restored))throw new IOException("Текст и форматированное представление заметки не совпадают; оригинал сохранён");
        }else appendText(Objects.toString(plain,""));
        clearUndoRedo();select(TextPos.ZERO);getModel().addListener(e->changed.run());
        addEventFilter(MouseEvent.MOUSE_PRESSED,e->{if(e.getButton()==MouseButton.PRIMARY)setInsertStyles(null);});
        addEventFilter(KeyEvent.KEY_PRESSED,e->{switch(e.getCode()){case LEFT,RIGHT,UP,DOWN,HOME,END,PAGE_UP,PAGE_DOWN,ESCAPE->setInsertStyles(null);default->{if(e.isShortcutDown()&&Set.of(KeyCode.Z,KeyCode.Y,KeyCode.A).contains(e.getCode()))setInsertStyles(null);}}});
        addEventFilter(KeyEvent.KEY_PRESSED,e->{if(!isEditable())return;if(e.isShortcutDown()){if(e.isShiftDown()&&e.getCode()==KeyCode.V){pastePlain();e.consume();return;}switch(e.getCode()){case B->toggle(StyleAttributeMap.BOLD);case I->toggle(StyleAttributeMap.ITALIC);case U->toggle(StyleAttributeMap.UNDERLINE);case V->{if(Clipboard.getSystemClipboard().hasImage()){try{pasteImage();}catch(IOException ex){showImageError(ex);} }else return;}default->{return;}}e.consume();}else if(!e.isShiftDown()&&!e.isAltDown()){
            if(e.getCode()==KeyCode.ENTER&&continueList())e.consume();
            else if(e.getCode()==KeyCode.BACK_SPACE&&removeMarker())e.consume();
        }});
        // Intercept before the rich-text selection behavior moves the caret.
        addEventFilter(MouseEvent.MOUSE_PRESSED,e->{
            if(e.getButton()==MouseButton.PRIMARY&&taskBox(e)!=null)e.consume();
        });
        addEventFilter(MouseEvent.MOUSE_CLICKED,e->{
            CheckBox box=taskBox(e);
            if(box!=null&&e.getButton()==MouseButton.PRIMARY){
                if(isEditable()&&e.isStillSincePress())box.fire();
                e.consume();
            }
        });
        setAccessibleHelp("Ctrl+Enter — отметить или снять отметку текущего пункта");
        addEventFilter(KeyEvent.KEY_PRESSED,e->{
            if(isEditable()&&e.isShortcutDown()&&e.getCode()==KeyCode.ENTER&&getCaretPosition()!=null&&checkLine(getCaretPosition().index())){
                toggleTask(getCaretPosition().index());e.consume();
            }
        });
    }
    private static CheckBox taskBox(MouseEvent event){
        for(var n=event.getPickResult().getIntersectedNode();n!=null;n=n.getParent()){
            if(n instanceof CheckBox box&&box.getStyleClass().contains("note-task"))return box;
            if(n instanceof NoteEditor)break;
        }
        return null;
    }
    // Keep the text segment for offsets, clipboard and undo. Only decorate visible paragraphs.
    @Override protected RichTextAreaSkin createDefaultSkin(){
        return new RichTextAreaSkin(this){
            @Override public void applyStyles(CellContext context,StyleAttributeMap attrs,boolean paragraph){
                super.applyStyles(context,attrs,paragraph);
                if(!paragraph&&context.getNode() instanceof Text t&&attrs!=null
                        &&MARKER_FONT.equals(attrs.getFontFamily())&&("☐".equals(t.getText())||"☑".equals(t.getText()))){
                    t.getStyleClass().add("task-placeholder");
                }
                if(paragraph&&context.getNode() instanceof TextFlow flow&&!flow.getChildren().isEmpty()
                        &&flow.getChildren().getFirst() instanceof Text marker&&marker.getStyleClass().contains("task-placeholder")){
                    decorateTask(flow,marker);
                }
            }
        };
    }
    private void decorateTask(TextFlow flow,Text marker){
        CheckBox box=new CheckBox();
        box.setManaged(false);box.setFocusTraversable(false);box.setPickOnBounds(true);
        box.getStyleClass().add("note-task");
        box.setSkin(new PackCheckBoxes.PackSkin(box));
        box.setSelected("☑".equals(marker.getText()));
        box.setAccessibleText(box.isSelected()?"Снять отметку":"Отметить выполненным");
        box.disableProperty().bind(editableProperty().not());
        box.setCursor(Cursor.HAND);
        box.setOnAction(e->{
            var b=box.localToScreen(box.getLayoutBounds());
            if(b==null)return;
            TextPos pos=getTextPosition(b.getCenterX(),b.getCenterY());
            if(pos!=null&&isEditable()&&checkLine(pos.index()))toggleTask(pos.index());
        });
        Runnable align=()->{
            var b=marker.getBoundsInParent();
            double side=Math.max(14,Math.min(b.getWidth()+2,b.getHeight()));
            box.resizeRelocate(Math.round(b.getMinX()),Math.round(b.getCenterY()-side/2),side,side);
        };
        marker.boundsInParentProperty().addListener((o,a,b)->align.run());
        marker.setOpacity(0);flow.getChildren().add(box);align.run();
    }
    private boolean checkLine(int index){
        if(index<0||index>=getParagraphCount())return false;String line=getPlainText(index);return line.startsWith("☐ ")||line.startsWith("☑ ");
    }
    void toggleTask(int index){
        if(!isEditable()||index<0||index>=getParagraphCount()||!checkLine(index))return;
        var selection=getSelection();
        var markerStyle=getModel().getStyleAttributeMap(null,TextPos.ofLeading(index,0),false);
        if(markerStyle==null)markerStyle=StyleAttributeMap.EMPTY;
        replaceText(TextPos.ofLeading(index,0),TextPos.ofLeading(index,1),StyledInput.of(getPlainText(index).startsWith("☐")?"☑":"☐",markerStyle));
        if(selection!=null&&selection.getCaret().index()==index&&selection.getCaret().offset()>=2)select(selection.getAnchor(),selection.getCaret());
        else select(TextPos.ofLeading(index,2));
        requestFocus();
    }
    void paragraphStyle(StyleAttributeMap map){
        if(!isEditable())return;
        var selection=getSelection();if(selection==null)return;
        applyStyle(TextPos.ofLeading(firstParagraph(),0),getParagraphEnd(lastParagraph()),map);
        select(selection.getAnchor(),selection.getCaret());requestFocus();

    }
    /** A link is resolved only at its marker, not to an arbitrary first link on the line. */
    String linkedNoteAt(TextPos pos){
        if(pos==null||pos.index()<0||pos.index()>=getParagraphCount())return null;
        var matcher=Pattern.compile("\\[orbita:note/([^\\]\\s]+)\\]").matcher(getPlainText(pos.index()));
        while(matcher.find())if(pos.offset()>=matcher.start()&&pos.offset()<matcher.end())return matcher.group(1);
        return null;
    }
    private static boolean sameSearchText(String stored,String decoded){if(stored.equals(decoded))return true;if(stored.length()!=decoded.length())return false;for(int i=0;i<stored.length();i++){char old=stored.charAt(i),now=decoded.charAt(i);if(old!=now&&!(now=='\ufffc'&&old==' '))return false;}return true;}
    private String canonicalParagraph(int index){var para=rawParagraph(index);StringBuilder out=new StringBuilder();for(int i=0;i<para.getSegmentCount();i++){var seg=para.getSegment(i);var attrs=seg.getStyleAttributeMap(null);if(attrs!=null&&attrs.get(StyleAttributeMap.EMBEDDED_IMAGE)!=null)out.append('\ufffc');else out.append(Objects.toString(seg.getText(),""));}return out.toString();}
    // JavaFX serializes an inline node as a space; retain a stable one-character image marker in the searchable plain representation.
    String getText(){StringJoiner out=new StringJoiner("\n");for(int i=0;i<getParagraphCount();i++)out.add(canonicalParagraph(i));return out.toString();}
    String rich()throws IOException{ByteArrayOutputStream out=new ByteArrayOutputStream();writeSource(null,RichTextFormatHandler.DATA_FORMAT,out);return Base64.getEncoder().encodeToString(out.toByteArray());}
    void writeSource(StyleResolver resolver,DataFormat format,OutputStream out)throws IOException{
        NoteModel model=(NoteModel)getModel();boolean before=model.displayMarkers;model.displayMarkers=false;
        try{model.write(resolver,format,out);}finally{model.displayMarkers=before;}
    }
    enum FormatState { OFF, ON, MIXED }
    private StyleAttributeMap caretStyle(){
        var s=getSelection();
        var a=s==null?StyleAttributeMap.EMPTY:getModel().getStyleAttributeMap(null,s.getCaret(),true);
        if(a==null)a=StyleAttributeMap.EMPTY;
        var insert=getInsertStyles();return insert==null?a:insert;
    }
    /** Inspect whole intersecting segments, excluding the unselected end boundary. */
    FormatState formatState(java.util.function.Predicate<StyleAttributeMap> test){
        var s=getSelection();if(s==null||s.isCollapsed())return test.test(caretStyle())?FormatState.ON:FormatState.OFF;
        TextPos from=s.getMin(),to=s.getMax();boolean on=false,off=false;
        for(int i=from.index();i<=to.index()&&i<getParagraphCount();i++){
            int start=i==from.index()?from.offset():0,end=i==to.index()?to.offset():getPlainText(i).length();
            if(checkLine(i)&&end>2)start=Math.max(2,start);
            if(end<=start)continue;
            var p=rawParagraph(i);int offset=0;
            for(int j=0;j<p.getSegmentCount();j++){
                var seg=p.getSegment(j);int next=offset+seg.getTextLength();
                if(next>start&&offset<end&&next>offset){
                    var attrs=seg.getStyleAttributeMap(null);
                    if(attrs!=null&&attrs.get(StyleAttributeMap.EMBEDDED_IMAGE)!=null){offset=next;continue;}
                    if(test.test(attrs==null?StyleAttributeMap.EMPTY:attrs))on=true;else off=true;
                    if(on&&off)return FormatState.MIXED;
                }
                offset=next;
            }
        }
        return on?FormatState.ON:off?FormatState.OFF:test.test(caretStyle())?FormatState.ON:FormatState.OFF;
    }
    FormatState formatState(StyleAttribute<Boolean> attribute){return formatState(a->a.getBoolean(attribute));}
    void toggle(StyleAttribute<Boolean> attribute){if(isEditable())style(StyleAttributeMap.of(attribute,formatState(attribute)!=FormatState.ON));}
    void style(StyleAttributeMap map){
        if(!isEditable())return;
        var s=getSelection();
        if(s!=null&&!s.isCollapsed()){
            TextPos anchor=s.getAnchor(),caret=s.getCaret();
            setInsertStyles(null);
            applyStyle(s.getMin(),s.getMax(),map);
            requestFocus();select(anchor,caret);
        }else{
            // JavaFX uses explicit insertStyles rather than inheriting the surrounding styles.
            var before=caretStyle();requestFocus();setInsertStyles(before.combine(map));
        }
    }
    record Match(int start,int end){}
    List<Match> matches(String query){
        if(query==null||query.isEmpty())return List.of();
        Matcher matcher=Pattern.compile(Pattern.quote(query),Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE).matcher(getText());
        var found=new ArrayList<Match>();
        while(matcher.find())found.add(new Match(matcher.start(),matcher.end()));
        return List.copyOf(found);
    }
    private TextPos positionAt(int offset){
        for(int p=0;p<getParagraphCount();p++){
            int length=getPlainText(p).length();
            if(offset<=length)return offset==length?getParagraphEnd(p):TextPos.ofLeading(p,offset);
            offset-=length+1;
        }
        return getDocumentEnd();
    }
    boolean selectedMatch(Match match){
        var s=getSelection();
        return s!=null&&s.getMin().isSameInsertionIndex(positionAt(match.start()))
            &&s.getMax().isSameInsertionIndex(positionAt(match.end()));
    }
    void selectMatch(Match match){select(positionAt(match.start()),positionAt(match.end()));}
    boolean codeActive(){return codeState()==FormatState.ON;}
    FormatState codeState(){return formatState(a->"Monospaced".equals(a.getFontFamily()));}
    void pastePlain(){if(isEditable())paste(DataFormat.PLAIN_TEXT);}
    void pasteWithImages(){if(!isEditable())return;if(Clipboard.getSystemClipboard().hasImage()){try{pasteImage();}catch(IOException ex){showImageError(ex);}}else paste();}
    void clearFormatting(){if(!isEditable())return;var selection=getSelection();if(selection==null||selection.isCollapsed()){setInsertStyles(StyleAttributeMap.EMPTY);return;}var a=selection.getMin();var b=selection.getMax();var original=new ArrayList<StyledSegment>();for(int p=a.index();p<=b.index();p++){if(p>a.index())original.add(StyledSegment.LINE_BREAK);if(p>a.index()||a.offset()==0)appendParagraphAttributes(original,p);appendSlice(original,p,p==a.index()?a.offset():0,p==b.index()?b.offset():getPlainText(p).length());}var stripped=new ArrayList<StyledSegment>();for(var seg:original){var attrs=seg.getStyleAttributeMap(null);if(seg.getType()==StyledSegment.Type.TEXT&&(attrs==null||attrs.get(StyleAttributeMap.EMBEDDED_IMAGE)==null))stripped.add(StyledSegment.of(seg.getText(),StyleAttributeMap.EMPTY));else stripped.add(seg);}replaceText(a,b,input(stripped));select(selection.getAnchor(),selection.getCaret());requestFocus();}
    void toggleCode(){style(StyleAttributeMap.builder().setFontFamily(codeActive()?"PT Sans":"Monospaced").build());}
    double headingSize(){var a=getActiveStyleAttributeMap();return a==null?0:a.getDouble(StyleAttributeMap.FONT_SIZE,0);}
    private int firstParagraph(){var s=getSelection();return s==null?0:s.getMin().index();}
    private int lastParagraph(){var s=getSelection();if(s==null)return 0;int last=s.getMax().index();return last>firstParagraph()&&s.getMax().offset()==0?last-1:last;}
    private static boolean prefixMatches(String line,String prefix){if(prefix.equals("1. "))return line.matches("^[0-9]+\\. .*");if(prefix.equals("☐ "))return line.startsWith("☐ ")||line.startsWith("☑ ");return line.startsWith(prefix);}
    boolean prefixActive(String prefix){for(int p=firstParagraph();p<=lastParagraph();p++)if(!prefixMatches(getPlainText(p),prefix))return false;return true;}
    FormatState paragraphState(java.util.function.IntPredicate check){boolean on=false,off=false;for(int p=firstParagraph();p<=lastParagraph();p++){if(check.test(p))on=true;else off=true;}return on&&off?FormatState.MIXED:on?FormatState.ON:FormatState.OFF;}
    FormatState prefixState(String prefix){return paragraphState(p->prefixMatches(getPlainText(p),prefix));}
    FormatState headingState(double size){return paragraphState(p->{var para=rawParagraph(p);boolean found=false;for(int i=0;i<para.getSegmentCount();i++){var seg=para.getSegment(i);var a=seg.getStyleAttributeMap(null);if(seg.getTextLength()==0||a!=null&&a.get(StyleAttributeMap.EMBEDDED_IMAGE)!=null)continue;found=true;if(a==null||Math.abs(a.getDouble(StyleAttributeMap.FONT_SIZE,0)-size)>.01)return false;}return found;});}
    void heading(double size){if(!isEditable())return;var s=getSelection();int first=firstParagraph(),last=lastParagraph();boolean active=headingState(size)==FormatState.ON;
        // H1/H2 change paragraph size only; independent manual bold/italic remain intact.
        applyStyle(TextPos.ofLeading(first,0),getParagraphEnd(last),StyleAttributeMap.builder().setFontSize(active?14:size).build());if(s!=null)select(s.getAnchor(),s.getCaret());requestFocus();}
    private static StyledInput input(List<StyledSegment> segments){var it=segments.iterator();return new StyledInput(){public StyledSegment nextSegment(){return it.hasNext()?it.next():null;}public void close(){}};}
    private void appendSlice(List<StyledSegment> out,int p,int from,int to){var para=rawParagraph(p);int off=0;for(int k=0;k<para.getSegmentCount();k++){var seg=para.getSegment(k);int end=off+seg.getTextLength();if(end>from&&off<to){int a=Math.max(0,from-off),b=Math.min(seg.getTextLength(),to-off);if(b>a)out.add(a==0&&b==seg.getTextLength()?seg:seg.subSegment(a,b));}off=end;}}
    private void appendParagraphAttributes(List<StyledSegment> out,int p){var a=rawParagraph(p).getParagraphAttributes();if(a!=null)out.add(StyledSegment.ofParagraphAttributes(a));}
    private TextPos adjusted(TextPos old,int first,int last,int[] removed,int[] added){int p=old.index();if(p<first||p>last)return old;int i=p-first;int off=old.offset();return TextPos.ofLeading(p,Math.min(getPlainText(p).length(),off<=removed[i]?added[i]:off-removed[i]+added[i]));}
    void prefix(String value){if(!isEditable())return;var selected=getSelection();if(selected==null)return;int first=firstParagraph(),last=lastParagraph();boolean remove=prefixActive(value);int[] removed=new int[last-first+1],added=new int[removed.length];var segments=new ArrayList<StyledSegment>();int ordinal=1;
        for(int p=first;p<=last;p++){if(p>first)segments.add(StyledSegment.LINE_BREAK);appendParagraphAttributes(segments,p);String line=getPlainText(p);Matcher m=LIST.matcher(line);int old=m.find()?m.end():0;String replacement=remove?"":value.equals("1. ")?(ordinal++)+". ":value.equals("☐ ")&&checkLine(p)?line.substring(0,2):value;removed[p-first]=old;added[p-first]=replacement.length();if(!replacement.isEmpty())segments.add(StyledSegment.of(replacement));appendSlice(segments,p,old,line.length());}
        // One replace = one undo step; preserve unaffected rich segments and paragraph styles.
        TextPos a=selected.getAnchor(),c=selected.getCaret();replaceText(TextPos.ofLeading(first,0),getParagraphEnd(last),input(segments));select(adjusted(a,first,last,removed,added),adjusted(c,first,last,removed,added));requestFocus();}
    private boolean quoted(int p){var attrs=rawParagraph(p).getParagraphAttributes();return attrs!=null&&attrs.getDouble(StyleAttributeMap.SPACE_LEFT,0)==12&&attrs.getDouble(StyleAttributeMap.SPACE_RIGHT,0)==8;}
    boolean quoteActive(){return quoteState()==FormatState.ON;}
    FormatState quoteState(){return paragraphState(this::quoted);}
    void toggleQuote(Theme theme){if(!isEditable())return;var selection=getSelection();if(selection==null)return;boolean active=quoteActive();var color=javafx.scene.paint.Color.web(theme.surface()).interpolate(javafx.scene.paint.Color.web(theme.accent()),.08);var style=StyleAttributeMap.builder().setBackground(active?javafx.scene.paint.Color.TRANSPARENT:color).setSpaceLeft(active?0:12).setSpaceRight(active?0:8).setSpaceAbove(active?0:4).setSpaceBelow(active?0:4).build();applyStyle(TextPos.ofLeading(firstParagraph(),0),getParagraphEnd(lastParagraph()),style);select(selection.getAnchor(),selection.getCaret());requestFocus();}
    void pasteImage()throws IOException{var img=Clipboard.getSystemClipboard().getImage();if(img==null||img.isError())throw new IOException("В буфере нет изображения");image(ImagePreviewData.inspect(png(img)));}
    static byte[] png(javafx.scene.image.Image img)throws IOException{int w=(int)img.getWidth(),h=(int)img.getHeight();if(w<1||h<1||(long)w*h>4_000_000)throw new IOException("Изображение слишком велико. Прикрепите файл как вложение.");var b=new java.awt.image.BufferedImage(w,h,java.awt.image.BufferedImage.TYPE_INT_ARGB);var pixels=img.getPixelReader();if(pixels==null)throw new IOException("Изображение недоступно");for(int y=0;y<h;y++)for(int x=0;x<w;x++)b.setRGB(x,y,pixels.getArgb(x,y));var out=new ByteArrayOutputStream();javax.imageio.ImageIO.write(b,"png",out);return out.toByteArray();}
    private void showImageError(IOException ex){var a=new Alert(Alert.AlertType.WARNING,ex.getMessage());a.initOwner(getScene().getWindow());a.show();}
    int replaceMatches(String query,String replacement,boolean all,int current){if(!isEditable()||query==null||query.isEmpty()||query.indexOf('\ufffc')>=0)return 0;var matches=matches(query);if(matches.isEmpty())return 0;if(!all){var m=matches.get(Math.clamp(current,0,matches.size()-1));TextPos a=positionAt(m.start()),b=positionAt(m.end());var attrs=getModel().getStyleAttributeMap(null,a,false);select(replaceText(a,b,StyledInput.of(replacement,attrs==null?StyleAttributeMap.EMPTY:attrs)));return 1;}
        // Replace in a single document transaction, retaining the segments outside matches.
        var segments=new ArrayList<StyledSegment>();Pattern pattern=Pattern.compile(Pattern.quote(query),Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE);int count=0;
        for(int p=0;p<getParagraphCount();p++){if(p>0)segments.add(StyledSegment.LINE_BREAK);appendParagraphAttributes(segments,p);String line=canonicalParagraph(p);Matcher m=pattern.matcher(line);int off=0;while(m.find()){appendSlice(segments,p,off,m.start());var attrs=getModel().getStyleAttributeMap(null,TextPos.ofLeading(p,m.start()),false);if(!replacement.isEmpty())segments.add(StyledSegment.of(replacement,attrs==null?StyleAttributeMap.EMPTY:attrs));off=m.end();count++;}appendSlice(segments,p,off,line.length());}
        if(count>0){replaceText(TextPos.ZERO,getDocumentEnd(),input(segments));select(TextPos.ZERO);}return count;}
    List<Integer> headingParagraphs(){var result=new ArrayList<Integer>();for(int p=0;p<getParagraphCount();p++){var para=rawParagraph(p);if(para.getSegmentCount()>0){var a=para.getSegment(0).getStyleAttributeMap(null);if(a!=null&&a.getDouble(StyleAttributeMap.FONT_SIZE,0)>=18)result.add(p);}}return result;}
    void gotoParagraph(int p){select(TextPos.ofLeading(Math.clamp(p,0,getParagraphCount()-1),0));requestFocus();}
    void image(ImagePreviewData data)throws IOException{
        if(data.bytes().length>1024*1024)throw new IOException("Для встроенного изображения лимит 1 МиБ; больший файл можно прикрепить как вложение");if(rich().length()>4*1024*1024)throw new IOException("Достигнут лимит форматированной заметки");
        var embedded=EmbeddedImage.of(data.bytes(),data.width(),data.height(),Math.min(480,data.width()),EmbeddedImage.AUTO,true);var sel=getSelection();TextPos pos=sel==null?getDocumentEnd():sel.getCaret();select(insertText(pos,"\ufffc",StyleAttributeMap.of(StyleAttributeMap.EMBEDDED_IMAGE,embedded)));setInsertStyles(StyleAttributeMap.EMPTY);requestFocus();
    }
    String markdown(){return markdown(im->"[Изображение]");}
    String markdown(java.util.function.Function<EmbeddedImage,String> renderImage){
        StringJoiner out=new StringJoiner("\n");
        for(int i=0;i<getParagraphCount();i++){
            var p=rawParagraph(i);StringBuilder line=new StringBuilder();var paragraph=p.getParagraphAttributes();
            if(paragraph!=null&&paragraph.getDouble(StyleAttributeMap.SPACE_LEFT,0)==12&&paragraph.getDouble(StyleAttributeMap.SPACE_RIGHT,0)==8)line.append("> ");
            String plain=getPlainText(i);Matcher list=LIST.matcher(plain);int prefix=0;
            if(list.find()){
                String marker=list.group();prefix=marker.length();
                line.append(marker.equals("• ")?"- ":marker.equals("☐ ")?"- [ ] ":marker.equals("☑ ")?"- [x] ":marker);
            }
            boolean heading=false,firstText=true;int offset=0;
            for(int j=0;j<p.getSegmentCount();j++){
                var seg=p.getSegment(j);var a=seg.getStyleAttributeMap(null);if(a==null)a=StyleAttributeMap.EMPTY;
                String t=Objects.toString(seg.getText(),"");int start=offset;offset+=seg.getTextLength();
                if(offset<=prefix)continue;
                if(a.get(StyleAttributeMap.EMBEDDED_IMAGE)!=null){line.append(renderImage.apply(a.get(StyleAttributeMap.EMBEDDED_IMAGE)));continue;}
                if(start<prefix)t=t.substring(Math.min(t.length(),prefix-start));
                if(firstText&&!t.isBlank()){
                    firstText=false;double size=a.getDouble(StyleAttributeMap.FONT_SIZE,0);
                    if(prefix==0&&size>=18){line.append(size>=22?"# ":"## ");heading=true;}
                }
                if(!t.isBlank()){
                    int left=0,right=t.length();while(left<right&&Character.isWhitespace(t.charAt(left)))left++;while(right>left&&Character.isWhitespace(t.charAt(right-1)))right--;
                    String leading=t.substring(0,left),trailing=t.substring(right);t=t.substring(left,right);
                    if("Monospaced".equals(a.getFontFamily()))t="`"+t.replace("`","\\`")+"`";
                    if(a.isBold()&&!heading)t="**"+t+"**";if(a.isItalic())t="*"+t+"*";if(a.isStrikeThrough())t="~~"+t+"~~";if(a.isUnderline())t="<u>"+t+"</u>";
                    t=leading+t+trailing;
                }
                line.append(t);
            }
            out.add(line.toString());
        }
        return out.toString();
    }
    private boolean removeMarker(){
        var s=getSelection();if(s==null||!s.isCollapsed())return false;
        int p=s.getCaret().index();Matcher m=LIST.matcher(getPlainText(p));
        if(!m.find()||s.getCaret().offset()!=m.end())return false;
        select(replaceText(TextPos.ofLeading(p,0),s.getCaret(),""));return true;
    }
    private boolean continueList(){var s=getSelection();if(s==null||!s.isCollapsed())return false;int p=s.getCaret().index();String line=getPlainText(p);Matcher m=LIST.matcher(line);if(!m.find()||s.getCaret().offset()<m.end())return false;String prefix=m.group();if(line.length()==prefix.length()){replaceText(TextPos.ofLeading(p,0),getParagraphEnd(p),"");return true;}if(prefix.startsWith("☑"))prefix="☐ ";else if(Character.isDigit(prefix.charAt(0))){try{prefix=(Math.incrementExact(Integer.parseInt(prefix.substring(0,prefix.indexOf('.')))))+". ";}catch(NumberFormatException|ArithmeticException ignored){prefix="1. ";}}TextPos end=insertText(s.getCaret(),"\n"+prefix,StyleAttributeMap.EMPTY);select(end);return true;}
}
