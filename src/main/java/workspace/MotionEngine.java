package workspace;

import javafx.animation.*;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.layout.Region;
import javafx.util.Duration;
import java.util.*;

/** A single animation per node. Interruptions normalize visual state, never queue transitions. */
final class MotionEngine implements AutoCloseable {
 private final Map<Node,Timeline> active=new IdentityHashMap<>();
 private final Set<Node> disappearing=Collections.newSetFromMap(new IdentityHashMap<>());
 private final Map<Node,ScaleTransition> hoverActive=new IdentityHashMap<>();
 private final Set<Node> hoverScaled=Collections.newSetFromMap(new WeakHashMap<>());
 private boolean enabled=true;private double speed=1;
 void configure(boolean enabled,double speed){this.enabled=enabled;this.speed=Math.max(.5,Math.min(2,speed));if(!enabled)finishAll();}
 boolean enabled(){return enabled;}
 double speed(){return speed;}
 private Duration time(double ms){return Duration.millis(ms/speed);}
 private void stop(Node n){Timeline t=active.remove(n);if(t!=null)t.stop();disappearing.remove(n);}
 void hover(Node n){
    javafx.animation.ScaleTransition t=new javafx.animation.ScaleTransition(time(115),n);
    n.hoverProperty().addListener((o,a,b)->{
        t.stop();hoverActive.remove(n);
        if(!enabled){hoverScaled.remove(n);n.setScaleX(1);n.setScaleY(1);return;}
        double scale=b?1.018:1;
        hoverScaled.add(n);hoverActive.put(n,t);
        t.setDuration(time(115));t.setToX(scale);t.setToY(scale);
        t.setOnFinished(e->{hoverActive.remove(n,t);if(!b)hoverScaled.remove(n);});
        t.playFromStart();
    });
 }
 void folder(Node n,int direction){
    reset(n);if(!enabled)return;
    n.setScaleX(.98);n.setScaleY(.98);
    enter(n,200,20*direction,0);
    Timeline t=active.get(n);
    if(t!=null){
        t.stop();t.getKeyFrames().add(new KeyFrame(time(200),new KeyValue(n.scaleXProperty(),1,Interpolator.EASE_BOTH),
            new KeyValue(n.scaleYProperty(),1,Interpolator.EASE_BOTH)));t.playFromStart();
    }
 }
 void reset(Node n){stop(n);if(!n.scaleXProperty().isBound())n.setScaleX(1);if(!n.scaleYProperty().isBound())n.setScaleY(1);n.setOpacity(1);n.setTranslateX(0);n.setTranslateY(0);}
 void enter(Node n,double ms,double dx,double dy){if(!enabled){reset(n);return;}stop(n);n.setOpacity(.72);n.setTranslateX(dx);n.setTranslateY(dy);animate(n,ms,1,0,0,()->{});}
 void visibility(Node n,boolean visible,double ms,double dy){if(visible){if(n.isVisible()&&!disappearing.contains(n))return;stop(n);n.setManaged(true);n.setVisible(true);n.setOpacity(.12);n.setTranslateY(dy);if(enabled)animate(n,ms,1,0,0,()->{});else reset(n);}else{if(!n.isVisible()||disappearing.contains(n))return;stop(n);if(!enabled){hide(n);return;}disappearing.add(n);animate(n,ms,0,0,dy,()->hide(n));}}
 boolean targetVisible(Node n){return n.isVisible()&&!disappearing.contains(n);}
 private void hide(Node n){n.setVisible(false);n.setManaged(false);n.setOpacity(1);n.setTranslateX(0);n.setTranslateY(0);}
 private void animate(Node n,double ms,double opacity,double x,double y,Runnable end){Timeline t=new Timeline(new KeyFrame(time(ms),new KeyValue(n.opacityProperty(),opacity,Interpolator.EASE_BOTH),new KeyValue(n.translateXProperty(),x,Interpolator.EASE_BOTH),new KeyValue(n.translateYProperty(),y,Interpolator.EASE_BOTH)));active.put(n,t);t.setOnFinished(e->{if(active.get(n)!=t)return;active.remove(n);disappearing.remove(n);end.run();});t.play();}
 void finishAll(){
    for(Node n:List.copyOf(active.keySet())){boolean hide=disappearing.contains(n);reset(n);if(hide)hide(n);}
    for(ScaleTransition t:List.copyOf(hoverActive.values()))t.stop();
    hoverActive.clear();
    for(Node n:List.copyOf(hoverScaled)){if(!n.scaleXProperty().isBound())n.setScaleX(1);if(!n.scaleYProperty().isBound())n.setScaleY(1);}
    hoverScaled.clear();
 }
 int running(){return active.size();}
 String stylesheet(){String css=".button,.toggle-button,.menu-button,.combo-box,.list-cell,.menu-item,.file-tile,.root,.sidebar,.page,.window-header,.status,.selection-bar{transition-duration:0ms;}";return "data:text/css;base64,"+Base64.getEncoder().encodeToString(css.getBytes(java.nio.charset.StandardCharsets.UTF_8));}
 @Override public void close(){finishAll();}
}
