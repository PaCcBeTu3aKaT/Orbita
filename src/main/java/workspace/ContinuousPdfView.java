package workspace;
import javafx.application.Platform;
import javafx.geometry.*;
import javafx.scene.control.*;
import javafx.scene.image.*;
import javafx.scene.layout.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
/** Virtualized page stream. Only cells near the viewport own a raster/task. */
final class ContinuousPdfView extends BorderPane implements AutoCloseable {
    private final ListView<Integer> list=new ListView<>();private final Path path;private String password;private final java.util.function.IntConsumer onPage;
    private final Set<Cell> cells=Collections.newSetFromMap(new WeakHashMap<>());private final Semaphore renders=new Semaphore(2);private boolean closed,updating;private String query="";private double zoom=1;private final Label percent=new Label("100%");private final PdfPreview.Page first;
    private final Image firstImage;
    ContinuousPdfView(Path path,String password,PdfPreview.Page first,Image firstImage,java.util.function.IntConsumer onPage){
        this.firstImage=firstImage;this.path=path;this.password=password;this.first=first;this.onPage=onPage;
        list.setId("pdf-continuous-pages");list.setItems(javafx.collections.FXCollections.observableArrayList(java.util.stream.IntStream.rangeClosed(1,first.count()).boxed().toList()));list.setCellFactory(v->{Cell c=new Cell();cells.add(c);return c;});list.getSelectionModel().selectedItemProperty().addListener((o,a,b)->{if(!updating&&b!=null)onPage.accept(b);});setCenter(list);
        HBox bar=new HBox(6,PreviewControls.icon("zoom-out","Уменьшить",()->zoom(.8)),percent,PreviewControls.icon("zoom-in","Увеличить",()->zoom(1.25)),PreviewControls.button("Вписать",()->{zoom=1;resize();}));bar.setAlignment(Pos.CENTER_LEFT);setBottom(bar);list.widthProperty().addListener((o,a,b)->resize());list.addEventFilter(javafx.scene.input.ScrollEvent.SCROLL,e->{if(e.isControlDown()){zoom(e.getDeltaY()>0?1.15:1/1.15);e.consume();}});
    }
    private void zoom(double factor){zoom=Math.max(.4,Math.min(1,zoom*factor));resize();}
    private void resize(){percent.setText(Math.round(zoom*100)+"%");for(Cell c:List.copyOf(cells))c.resizePage();}
    void highlight(String text){query=text;for(Cell c:List.copyOf(cells))c.paint();}
    void reveal(int page){updating=true;list.getSelectionModel().select(Integer.valueOf(page));list.scrollTo(page-1);updating=false;}
    private final class Cell extends ListCell<Integer>{
        final ImageView image=new ImageView();final Label caption=new Label();final Label message=new Label();final javafx.scene.canvas.Canvas overlay=new javafx.scene.canvas.Canvas();final StackPane picture=new StackPane(image,overlay);final VBox page=new VBox(5,caption,picture,message);Thread task;long token;List<PdfPreview.Glyph> glyphs=List.of();int anchor=-1,end=-1;
        Cell(){image.setPreserveRatio(true);image.setSmooth(true);page.setAlignment(Pos.CENTER);page.setPadding(new Insets(8));setStyle("-fx-background-color:transparent;");overlay.setMouseTransparent(true);overlay.setFocusTraversable(true);overlay.setOnMousePressed(e->{if(!glyphs.isEmpty()&&e.getButton()==javafx.scene.input.MouseButton.PRIMARY){overlay.requestFocus();anchor=end=nearest(e.getX(),e.getY());paint();e.consume();}});overlay.setOnMouseDragged(e->{if(anchor>=0){end=nearest(e.getX(),e.getY());paint();e.consume();}});overlay.setOnKeyPressed(e->{if(e.isShortcutDown()&&e.getCode()==javafx.scene.input.KeyCode.C){String selected=PdfGlyphSelection.selected(glyphs,anchor,end);if(!selected.isEmpty()){var c=new javafx.scene.input.ClipboardContent();c.putString(selected);javafx.scene.input.Clipboard.getSystemClipboard().setContent(c);}e.consume();}});}
        int nearest(double x,double y){return PdfGlyphSelection.nearest(glyphs,x/Math.max(1,overlay.getWidth()),y/Math.max(1,overlay.getHeight()));}
        void paint(){var gc=overlay.getGraphicsContext2D();double w=overlay.getWidth(),h=overlay.getHeight();gc.clearRect(0,0,w,h);var matches=PdfGlyphSelection.matches(glyphs,query);for(int i=0;i<glyphs.size();i++){boolean selected=anchor>=0&&i>=Math.min(anchor,end)&&i<=Math.max(anchor,end);if(!selected&&!matches.contains(i))continue;var g=glyphs.get(i);gc.setFill(selected?javafx.scene.paint.Color.rgb(72,135,222,.43):javafx.scene.paint.Color.rgb(248,191,40,.44));gc.fillRect(g.x()*w,g.y()*h,g.w()*w,g.h()*h);}}
        void resizePage(){double w=Math.max(100,Math.min(900,list.getWidth()-42)*zoom);image.setFitWidth(w);if(image.getImage()==null)message.setMinHeight(w*1.35);else{message.setMinHeight(0);overlay.setWidth(w);overlay.setHeight(w*image.getImage().getHeight()/image.getImage().getWidth());paint();}}
        @Override protected void updateItem(Integer n,boolean empty){super.updateItem(n,empty);cancel();image.setImage(null);glyphs=List.of();anchor=end=-1;overlay.setWidth(0);overlay.setHeight(0);overlay.setMouseTransparent(true);setGraphic(null);if(empty||n==null||closed)return;caption.setText("Страница "+n);message.setText("Подготовка страницы…");message.setVisible(true);message.setManaged(true);resizePage();setGraphic(page);if(n==first.number()&&first.textReady()){loaded(first,firstImage);return;}if(n==first.number())loaded(first,firstImage);long id=++token;String secret=password;task=Thread.ofVirtual().start(()->{boolean acquired=false;try{renders.acquire();acquired=true;var p=n==first.number()?PdfPreview.enrich(path,first,1400,secret):PdfPreview.read(path,n,1100,secret);if(Thread.currentThread().isInterrupted())return;
                Image decoded=n==first.number()?firstImage:new Image(new ByteArrayInputStream(p.png()));
                Platform.runLater(()->{if(!closed&&id==token&&Objects.equals(n,getItem()))loaded(p,decoded);});}catch(Exception e){if(!Thread.currentThread().isInterrupted())Platform.runLater(()->{if(!closed&&id==token){message.setText("Страница недоступна: "+e.getMessage());message.setMinHeight(50);}});}finally{if(acquired)renders.release();}});}
        void loaded(PdfPreview.Page p,Image decoded){glyphs=p.glyphs();anchor=end=-1;overlay.setMouseTransparent(glyphs.isEmpty());overlay.setCursor(glyphs.isEmpty()?javafx.scene.Cursor.DEFAULT:javafx.scene.Cursor.TEXT);image.setImage(decoded);message.setVisible(false);message.setManaged(false);resizePage();}
        void cancel(){token++;if(task!=null)task.interrupt();task=null;}
    }
    @Override public void close(){closed=true;password="";for(Cell c:List.copyOf(cells)){c.cancel();c.image.setImage(null);}cells.clear();list.getItems().clear();}
}
