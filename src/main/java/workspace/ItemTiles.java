package workspace;

import javafx.beans.value.ChangeListener;
import javafx.collections.*;
import javafx.css.PseudoClass;
import javafx.geometry.*;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.input.*;
import javafx.scene.layout.*;
import java.util.*;
import java.util.function.*;

/** Alternate view over the same list and selection model, not a second store of data. */
final class ItemTiles<T> extends VBox {
    private static final int PAGE_SIZE=72;
    private static final PseudoClass SELECTED=PseudoClass.getPseudoClass("selected");
    private final ObservableList<T> items;
    private final MultipleSelectionModel<T> selection;
    private final TilePane tiles=new TilePane();
    private final ScrollPane scroll=new ScrollPane(tiles);
    private final Label empty=UiLanguage.localized(new Label(),"Нет элементов");
    private final StackPane viewport=new StackPane(scroll,empty);
    private final HBox pager=new HBox(8);
    private final Label count=new Label();
    private final Button back=UiComponents.tool("chevron-left","Предыдущая страница",()->changePage(-1)), next=UiComponents.tool("chevron-right","Следующая страница",()->changePage(1));
    private final Function<T,Node> content;
    private final Function<T,ContextMenu> menus;
    private final Consumer<T> open;
    private final BiConsumer<Node,T> configure;
    private final Map<Integer,StackPane> cells=new LinkedHashMap<>();
    private int page,anchor=-1;
    private boolean active;
    ItemTiles(ObservableList<T> items,MultipleSelectionModel<T> selection,double width,double height,Function<T,Node> content,Function<T,ContextMenu> menus,Consumer<T> open,BiConsumer<Node,T> configure){
        super(6);RangeSelection.install(viewport,scroll,selection,()->cells);this.items=items;this.selection=selection;this.content=content;this.menus=menus;this.open=open;this.configure=configure;
        tiles.setHgap(8);tiles.setVgap(8);tiles.setPadding(new Insets(4));tiles.setAlignment(Pos.TOP_LEFT);tiles.setPrefTileWidth(width);tiles.setPrefTileHeight(height);tiles.getStyleClass().add("item-tiles");
        scroll.setFitToWidth(true);scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);scroll.getStyleClass().add("file-tile-scroll");VBox.setVgrow(viewport,Priority.ALWAYS);viewport.setMinHeight(0);scroll.setMinHeight(0);empty.getStyleClass().addAll("muted","empty-state");empty.visibleProperty().bind(javafx.beans.binding.Bindings.isEmpty(items));empty.setMouseTransparent(true);setMinSize(0,0);
        pager.setAlignment(Pos.CENTER);pager.getChildren().addAll(back,count,next);pager.managedProperty().bind(pager.visibleProperty());getChildren().setAll(viewport,pager);
        items.addListener((ListChangeListener<T>)c->{anchor=-1;if(active)rebuild();});selection.getSelectedIndices().addListener((ListChangeListener<Integer>)c->updateSelection());
        addEventFilter(KeyEvent.KEY_PRESSED,e->{
            if(e.isShortcutDown()&&e.getCode()==KeyCode.A&&selection.getSelectionMode()==SelectionMode.MULTIPLE){
                selection.selectAll();e.consume();
            }
        });
        setVisible(false);setManaged(false);
    }
    void revealSelection(){
        int selected=selection.getSelectedIndex();
        if(!active||selected<0)return;
        if(page!=selected/PAGE_SIZE){page=selected/PAGE_SIZE;rebuild();}
        javafx.application.Platform.runLater(()->{
            Node cell=cells.get(selected);
            if(!active||cell==null||selection.getSelectedIndex()!=selected||getScene()==null)return;
            applyCss();layout();
            double extent=tiles.getHeight()-scroll.getViewportBounds().getHeight();
            if(extent>0)scroll.setVvalue(Math.clamp(cell.getBoundsInParent().getMinY()/extent,0,1));
        });
    }
    void focusSelection(){
        Node target=cells.get(selection.getSelectedIndex());
        if(target==null)target=cells.get(page*PAGE_SIZE);
        if(target!=null)target.requestFocus();else scroll.requestFocus();
    }
    void refreshTiles(){if(active)rebuild();}
    void emptyText(String text){empty.setText(text);}
    void active(boolean value){active=value;setVisible(value);setManaged(value);if(value){int i=selection.getSelectedIndex();if(i>=0)page=i/PAGE_SIZE;rebuild();}else{cells.clear();tiles.getChildren().clear();}}
    private void changePage(int delta){page=Math.clamp(page+delta,0,Math.max(0,(items.size()-1)/PAGE_SIZE));rebuild();scroll.setVvalue(0);}
    private void rebuild(){if(!active)return;page=Math.clamp(page,0,Math.max(0,(items.size()-1)/PAGE_SIZE));cells.clear();tiles.getChildren().clear();int start=page*PAGE_SIZE,end=Math.min(items.size(),start+PAGE_SIZE);pager.setVisible(items.size()>PAGE_SIZE);count.setText((start+1)+"–"+end+" / "+items.size());back.setDisable(page==0);next.setDisable(end>=items.size());
        if(items.isEmpty())return;
        for(int i=start;i<end;i++){final int index=i;T item=items.get(i);StackPane tile=new StackPane(content.apply(item));tile.getStyleClass().addAll("item-tile","file-tile");tile.setUserData(item);tile.setFocusTraversable(true);tile.setAlignment(Pos.CENTER_LEFT);tile.setMinSize(tiles.getPrefTileWidth(),tiles.getPrefTileHeight());tile.setPrefSize(tiles.getPrefTileWidth(),tiles.getPrefTileHeight());tile.setMaxSize(tiles.getPrefTileWidth(),Region.USE_PREF_SIZE);tile.setOnMouseClicked(e->{if(e.getButton()==MouseButton.PRIMARY){tile.requestFocus();select(index,e.isShortcutDown(),e.isShiftDown());if(e.getClickCount()==2)open.accept(item);e.consume();}});tile.setOnContextMenuRequested(e->{if(!selection.isSelected(index))select(index,false,false);if(menus!=null){ContextMenu m=menus.apply(item);if(m!=null)m.show(tile,e.getScreenX(),e.getScreenY());}e.consume();});tile.setOnKeyPressed(e->{if(e.getCode()==KeyCode.ENTER){if(!selection.isSelected(index))select(index,false,false);open.accept(item);e.consume();}else if(e.getCode()==KeyCode.SPACE){select(index,e.isShortcutDown(),e.isShiftDown());e.consume();}});if(configure!=null)configure.accept(tile,item);cells.put(index,tile);tiles.getChildren().add(tile);}
        updateSelection();
    }
    private void select(int i,boolean shortcut,boolean shift){if(i<0||i>=items.size())return;if(selection.getSelectionMode()==SelectionMode.SINGLE){selection.clearAndSelect(i);anchor=i;return;}if(shift&&anchor>=0){if(!shortcut)selection.clearSelection();selection.selectRange(Math.min(i,anchor),Math.max(i,anchor)+1);}else if(shortcut){if(selection.isSelected(i))selection.clearSelection(i);else selection.select(i);anchor=i;}else{selection.clearAndSelect(i);anchor=i;}}
    private void updateSelection(){for(var e:cells.entrySet())e.getValue().pseudoClassStateChanged(SELECTED,selection.isSelected(e.getKey()));}
}
