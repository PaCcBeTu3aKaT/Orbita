package workspace;

import javafx.animation.*;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.beans.value.ChangeListener;
import javafx.event.EventHandler;
import javafx.geometry.Bounds;
import javafx.scene.*;
import javafx.scene.control.Control;
import javafx.scene.input.*;
import javafx.scene.layout.*;
import javafx.scene.shape.Rectangle;
import javafx.stage.Window;
import javafx.util.Duration;
import java.util.Objects;
import java.util.function.Supplier;

/** A single continuous surface grows from the button in both axes, above the layout. */
final class MorphSurface {
    private static final String ACTIVE="orbita.active-dropdown";
    private Control anchor;
    private final Supplier<Theme> theme;
    private final MotionEngine motion;
    private Runnable dismiss;
    private Pane host;
    private Scene scene;
    private Window window;
    private StackPane panel;
    private Region leftWing,rightWing;
    private StackPane expandedArrow;
    private Rectangle clip;
    private Timeline animation;
    private Node arrow;
    private String previousStyle;
    private boolean above,closing,finishing,geometryUpdating,preferAbove;
    private double desiredWidth,desiredHeight,height,closedAngle,arrowOpacity;
    private final DoubleProperty progress=new SimpleDoubleProperty();
    private final ChangeListener<Bounds> anchorBounds=(o,a,b)->updateGeometry();
    private final ChangeListener<javafx.scene.transform.Transform> transformListener=(o,a,b)->{if(!Objects.equals(a,b))updateGeometry();};
    private final EventHandler<MouseEvent> outside=e->{if(!inside(e.getTarget(),anchor)&&!inside(e.getTarget(),panel)&&!inside(e.getTarget(),leftWing)&&!inside(e.getTarget(),rightWing))dismiss.run();};
    private final EventHandler<KeyEvent> escape=e->{if(e.getCode()==KeyCode.ESCAPE){dismiss.run();anchor.requestFocus();e.consume();}else if(e.getCode()==KeyCode.TAB){dismiss.run();anchor.requestFocus();}};
    private final ChangeListener<Number> hostSize=(o,a,b)->{if(panel!=null){dismiss.run();finish();}};
    private final ChangeListener<Boolean> windowFocus=(o,a,b)->{if(!b){dismiss.run();finish();}};
    private final ChangeListener<Node> focusChanged=(o,a,b)->{if(!closing&&b!=null&&!inside(b,anchor)&&!inside(b,panel))dismiss.run();};
    private final EventHandler<ScrollEvent> scrollOutside=e->{if(!inside(e.getTarget(),anchor)&&!inside(e.getTarget(),panel))dismiss.run();};
    private final ChangeListener<Scene> detached=(o,a,b)->{if(b==null){dismiss.run();finish();}};
    MorphSurface(Control anchor,Supplier<Theme> theme,MotionEngine motion,Runnable dismiss){this.anchor=anchor;this.theme=theme;this.motion=motion;this.dismiss=dismiss;progress.addListener((o,a,b)->updateGeometry());}
    private static boolean inside(Object target,Node container){if(container==null)return false;for(Node n=target instanceof Node node?node:null;n!=null;n=n.getParent())if(n==container)return true;return false;}
    boolean open(Node content,double preferredWidth,double preferredHeight,boolean preferAbove,Node arrow){
        if(panel!=null&&closing&&panel.getChildren().contains(content)&&scene==anchor.getScene()){
            closing=false;panel.setMouseTransparent(false);if(motion.enabled())animate(false);else {if(animation!=null)animation.stop();progress.set(1);}return true;
        }
        finish();scene=anchor.getScene();if(scene==null||!(scene.getRoot() instanceof Pane root))return false;
        host=root;window=scene.getWindow();Bounds b=root.sceneToLocal(anchor.localToScene(anchor.getLayoutBounds()));
        if(b==null||b.getWidth()<1||b.getHeight()<1){scene=null;host=null;window=null;return false;}
        PopupPlacement place=PopupPlacement.fit(root.getWidth(),root.getHeight(),b.getMinX(),b.getMinY(),b.getWidth(),b.getHeight(),preferredWidth,preferredHeight,preferAbove);
        if(place==null){scene=null;host=null;window=null;return false;}
        if(scene.getProperties().get(ACTIVE) instanceof MorphSurface old&&old!=this){old.dismiss.run();old.finish();}
        scene.getProperties().put(ACTIVE,this);above=place.above();height=place.height();
        desiredWidth=preferredWidth;desiredHeight=preferredHeight;this.preferAbove=preferAbove;
        previousStyle=anchor.getStyle();this.arrow=arrow;closedAngle=arrow==null?0:arrow.getRotate();arrowOpacity=arrow==null?0:arrow.getOpacity();
        progress.set(0);
        panel=new StackPane(content);panel.setId("morph-dropdown-surface");panel.getStyleClass().addAll("morph-dropdown-surface","combo-box-popup");panel.setManaged(false);panel.setViewOrder(-10000);
        Theme t=theme.get();int r=t.radius();String radii=above?r+" "+r+" 0 0":"0 0 "+r+" "+r;
        panel.setStyle("-fx-background-color:"+t.surface()+";-fx-background-radius:"+radii+";-fx-padding:3;");
        clip=new Rectangle();panel.setClip(clip);
        leftWing=wing("morph-header-left");rightWing=wing("morph-header-right");
        host.getChildren().addAll(panel,leftWing,rightWing);
        if(arrow!=null&&arrowOpacity>.01){expandedArrow=Icons.icon("chevron-down",14);expandedArrow.setId("morph-expanded-arrow");expandedArrow.setManaged(false);expandedArrow.setMouseTransparent(true);expandedArrow.setViewOrder(-10002);expandedArrow.setVisible(false);host.getChildren().add(expandedArrow);}
        updateGeometry();if(panel==null)return false;panel.applyCss();panel.layout();
        scene.addEventFilter(MouseEvent.MOUSE_PRESSED,outside);scene.addEventFilter(KeyEvent.KEY_PRESSED,escape);scene.addEventFilter(ScrollEvent.SCROLL,scrollOutside);scene.focusOwnerProperty().addListener(focusChanged);anchor.sceneProperty().addListener(detached);
        anchor.localToSceneTransformProperty().addListener(transformListener);anchor.layoutBoundsProperty().addListener(anchorBounds);host.widthProperty().addListener(hostSize);host.heightProperty().addListener(hostSize);
        if(window!=null)window.focusedProperty().addListener(windowFocus);
        if(motion.enabled())animate(false);else progress.set(1);
        return true;
    }
    void fitContent(double width,double wanted){
        if(panel==null||closing)return;
        desiredWidth=width;desiredHeight=wanted;
        Bounds b=host.sceneToLocal(anchor.localToScene(anchor.getLayoutBounds()));
        var place=PopupPlacement.fit(host.getWidth(),host.getHeight(),b.getMinX(),b.getMinY(),b.getWidth(),b.getHeight(),width,wanted,preferAbove);
        if(place==null){dismiss.run();finish();return;}
        above=place.above();height=place.height();
        int r=theme.get().radius();
        panel.setStyle("-fx-background-color:"+theme.get().surface()+";-fx-background-radius:"+(above?r+" "+r+" 0 0":"0 0 "+r+" "+r)+";-fx-padding:3;");
        updateGeometry();if(panel!=null){panel.applyCss();panel.layout();}
    }
    private Region wing(String id){
        Region wing=new Region();wing.setId(id);wing.setManaged(false);wing.setViewOrder(-10001);wing.setPickOnBounds(true);
        wing.setOnMousePressed(e->e.consume());wing.setOnMouseClicked(e->{dismiss.run();e.consume();});return wing;
    }
    private void updateGeometry(){
        if(geometryUpdating||panel==null||host==null||anchor.getScene()!=scene)return;
        geometryUpdating=true;
        try{
            Bounds b=host.sceneToLocal(anchor.localToScene(anchor.getLayoutBounds()));
            PopupPlacement place=PopupPlacement.fit(host.getWidth(),host.getHeight(),b.getMinX(),b.getMinY(),b.getWidth(),b.getHeight(),desiredWidth,desiredHeight,preferAbove);
            if(place==null){dismiss.run();finish();return;}
            double x=place.x(),y=above?b.getMinY()-height:b.getMaxY();
            if(y<-1||y+height>host.getHeight()+1){dismiss.run();finish();return;}
            double p=progress.get(), visibleX=b.getMinX()+(x-b.getMinX())*p, visibleWidth=b.getWidth()+(place.width()-b.getWidth())*p;
            double visibleRight=visibleX+visibleWidth, left=Math.max(0,b.getMinX()-visibleX),right=Math.max(0,visibleRight-b.getMaxX());
            panel.resizeRelocate(x,y,place.width(),height);
            double clipLeft=Math.max(0,visibleX-x),clipRight=Math.min(place.width(),visibleRight-x);
            clip.setX(clipLeft);clip.setWidth(Math.max(0,clipRight-clipLeft));clip.setHeight(height*p);clip.setY(above?height*(1-p):0);
            Theme t=theme.get();int r=t.radius();
            setWing(leftWing,b.getMinX()-left,b.getMinY(),left,b.getHeight(),above?"0 0 0 "+r:r+" 0 0 0",t);
            setWing(rightWing,b.getMaxX(),b.getMinY(),right,b.getHeight(),above?"0 0 "+r+" 0":"0 "+r+" 0 0",t);
            String radii=above?"0 0 "+(right>.5?0:r)+" "+(left>.5?0:r):(left>.5?0:r)+" "+(right>.5?0:r)+" 0 0";
            String style=p<.001?previousStyle:previousStyle+";-fx-background-color:"+t.surface()+";-fx-background-radius:"+radii+";-fx-background-insets:0;";
            if(!style.equals(anchor.getStyle()))anchor.setStyle(style);
            if(arrow!=null){
                arrow.setRotate(closedAngle+180*p);
                boolean moved=expandedArrow!=null&&right>2;
                arrow.setOpacity(moved?0:arrowOpacity);
                if(expandedArrow!=null){expandedArrow.setVisible(moved);if(moved){Bounds ab=host.sceneToLocal(arrow.localToScene(arrow.getLayoutBounds()));expandedArrow.resizeRelocate(ab.getCenterX()+right-7,ab.getCenterY()-7,14,14);expandedArrow.setRotate(closedAngle+180*p);}}
            }
        }finally{geometryUpdating=false;}
    }
    private void setWing(Region wing,double x,double y,double w,double h,String radii,Theme t){
        String style="-fx-background-color:"+t.surface()+";-fx-background-radius:"+radii+";";
        if(!style.equals(wing.getStyle()))wing.setStyle(style);
        wing.resizeRelocate(x,y,w,h);wing.setVisible(w>.5);
    }
    private void animate(boolean reverse){
        if(animation!=null){
            double current=progress.get();
            animation.stop();progress.set(current);
        }
        double remaining=reverse?progress.get():1-progress.get();
        animation=new Timeline(new KeyFrame(Duration.millis(Math.max(1,220*remaining/motion.speed())),new KeyValue(progress,reverse?0:1,Interpolator.EASE_BOTH)));
        if(reverse)animation.setOnFinished(e->finish());animation.play();
    }
    void close(){if(panel==null||closing)return;closing=true;panel.setMouseTransparent(true);if(motion.enabled())animate(true);else finish();}
    void finish(){
        if(finishing)return;if(animation!=null){animation.stop();animation=null;}if(panel==null)return;finishing=true;
        if(arrow!=null){arrow.setRotate(closedAngle);arrow.setOpacity(arrowOpacity);}anchor.setStyle(previousStyle);if(host!=null){host.getChildren().removeAll(panel,leftWing,rightWing);if(expandedArrow!=null)host.getChildren().remove(expandedArrow);}panel.getChildren().clear();
        if(scene!=null){scene.removeEventFilter(MouseEvent.MOUSE_PRESSED,outside);scene.removeEventFilter(KeyEvent.KEY_PRESSED,escape);scene.removeEventFilter(ScrollEvent.SCROLL,scrollOutside);scene.focusOwnerProperty().removeListener(focusChanged);scene.getProperties().remove(ACTIVE,this);}anchor.sceneProperty().removeListener(detached);anchor.localToSceneTransformProperty().removeListener(transformListener);anchor.layoutBoundsProperty().removeListener(anchorBounds);if(host!=null){host.widthProperty().removeListener(hostSize);host.heightProperty().removeListener(hostSize);}if(window!=null)window.focusedProperty().removeListener(windowFocus);
        panel=null;leftWing=null;rightWing=null;expandedArrow=null;clip=null;arrow=null;closing=false;scene=null;host=null;window=null;finishing=false;
    }
    static void closeAll(Scene scene){if(scene!=null&&scene.getProperties().get(ACTIVE) instanceof MorphSurface surface){surface.dismiss.run();surface.finish();}}
}
