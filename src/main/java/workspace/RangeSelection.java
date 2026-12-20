package workspace;

import java.util.*;
import java.util.function.*;
import javafx.geometry.Point2D;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.input.*;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.Rectangle;

/** Drag in viewport coordinates, including when a paged grid starts at a nonzero index. */
final class RangeSelection {
    private final Rectangle frame=new Rectangle();
    private Point2D start;
    private final Set<Integer> previous=new HashSet<>();
    private boolean toggle, dragged;
    static void install(StackPane parent,Node view,MultipleSelectionModel<?> model,Supplier<Map<Integer,? extends Node>> cells){
        new RangeSelection(parent,view,model,cells);
    }
    static void table(StackPane parent,TableView<?> table){
        install(parent,table,table.getSelectionModel(),()->{
            Map<Integer,Node> rows=new HashMap<>();
            for(Node n:table.lookupAll(".table-row-cell"))if(n instanceof TableRow<?> row&&!row.isEmpty()&&row.isVisible())rows.put(row.getIndex(),row);
            return rows;
        });
    }
    private RangeSelection(StackPane parent,Node view,MultipleSelectionModel<?> model,Supplier<Map<Integer,? extends Node>> cells){
        frame.setManaged(false);frame.setMouseTransparent(true);frame.setVisible(false);
        frame.getStyleClass().add("marquee");parent.getChildren().add(frame);
        view.addEventFilter(MouseEvent.MOUSE_PRESSED,e->{
            start=null;dragged=false;frame.setVisible(false);
            if(e.getButton()!=MouseButton.PRIMARY||model.getSelectionMode()!=SelectionMode.MULTIPLE)return;
            for(Node n=e.getPickResult().getIntersectedNode();n!=null&&n!=view;n=n.getParent())
                if(n instanceof ScrollBar||n instanceof ButtonBase||n instanceof TextInputControl||n.getStyleClass().contains("column-header"))return;
            toggle=e.isShortcutDown();
            previous.clear();if(toggle||e.isShiftDown())previous.addAll(model.getSelectedIndices());
            start=parent.sceneToLocal(e.getSceneX(),e.getSceneY());
        });
        view.addEventFilter(MouseEvent.MOUSE_DRAGGED,e->{
            if(start==null||!e.isPrimaryButtonDown())return;
            Point2D point=parent.sceneToLocal(e.getSceneX(),e.getSceneY());
            if(!frame.isVisible()&&start.distance(point)<6)return;
            double x=Math.clamp(point.getX(),0,parent.getWidth()),y=Math.clamp(point.getY(),0,parent.getHeight());
            frame.setX(Math.min(start.getX(),x));frame.setY(Math.min(start.getY(),y));
            frame.setWidth(Math.max(1,Math.abs(start.getX()-x)));frame.setHeight(Math.max(1,Math.abs(start.getY()-y)));
            frame.setVisible(true);dragged=true;
            var hit=new TreeSet<Integer>();
            cells.get().forEach((i,n)->{
                if(n.isVisible()&&n.getScene()==parent.getScene()&&parent.sceneToLocal(n.localToScene(n.getLayoutBounds())).intersects(frame.getBoundsInParent()))hit.add(i);
            });
            applySelection(model,target(previous,hit,toggle));
            e.consume();
        });
        view.addEventFilter(MouseEvent.MOUSE_RELEASED,e->{start=null;if(dragged){frame.setVisible(false);e.consume();}});
        view.addEventFilter(MouseEvent.MOUSE_CLICKED,e->{if(dragged){dragged=false;e.consume();}});
        view.visibleProperty().addListener((o,a,b)->{if(!b)cancel();});
        view.sceneProperty().addListener((o,a,b)->{if(b==null)cancel();});
    }

    private void cancel(){start=null;dragged=false;frame.setVisible(false);}

    /** Ctrl operates on the original selection, Shift adds, plain drag replaces. */
    static SortedSet<Integer> target(Set<Integer> base,Set<Integer> hit,boolean toggle){
        var result=new TreeSet<>(base);
        for(int i:hit)if(!result.add(i)&&toggle)result.remove(i);
        return result;
    }

    /** Keep unchanged rows selected throughout the gesture. */
    static void applySelection(MultipleSelectionModel<?> model,Set<Integer> target){
        var add=new TreeSet<>(target);
        for(int i:List.copyOf(model.getSelectedIndices()))if(!add.remove(i))model.clearSelection(i);
        if(!add.isEmpty()){
            int first=add.pollFirst();
            model.selectIndices(first,add.stream().mapToInt(Integer::intValue).toArray());
        }
    }
}
