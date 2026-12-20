package workspace;

import javafx.animation.*;
import javafx.beans.property.*;
import javafx.geometry.*;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.shape.Rectangle;
import javafx.util.Duration;
import java.util.function.Supplier;

/** A deliberate in-flow exception to overlay menus, for content such as submission comments. */
final class InlineExpander extends VBox {
    private final Button header=new Button();
    private final StackPane arrow=new StackPane(Icons.icon("chevron-down",16));
    private final StackPane body;
    private final Rectangle clip=new Rectangle();
    private final DoubleProperty progress=new SimpleDoubleProperty();
    private final BooleanProperty expanded=new SimpleBooleanProperty();
    private Timeline animation;
    InlineExpander(String title,Node content,boolean initiallyExpanded,Supplier<Theme> theme,MotionEngine motion){
        setSpacing(0);getStyleClass().add("inline-expander");setId("inline-expander");
        header.setId("inline-expander-header");header.setMaxWidth(Double.MAX_VALUE);header.setAccessibleText(title);
        Label caption=UiLanguage.localized(new Label(),title);Region spacer=new Region();HBox.setHgrow(spacer,Priority.ALWAYS);
        HBox label=new HBox(8,caption,spacer,arrow);label.setAlignment(Pos.CENTER_LEFT);label.setMaxWidth(Double.MAX_VALUE);label.setMouseTransparent(true);header.setGraphic(label);header.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
        // Measure the real content after CSS and at the current width, rather than
        // capturing a pre-layout height that becomes stale on resizing or theme changes.
        body=new StackPane(content){
            @Override protected double computePrefHeight(double width){
                return Math.max(80,super.computePrefHeight(width))*progress.get();
            }
        };
        body.setId("inline-expander-body");body.setPadding(new Insets(8,10,10,10));body.setMinHeight(0);body.setMaxHeight(Region.USE_PREF_SIZE);body.setClip(clip);
        clip.widthProperty().bind(body.widthProperty());clip.heightProperty().bind(body.heightProperty());
        progress.addListener((o,a,before)->body.requestLayout());
        body.visibleProperty().bind(progress.greaterThan(0));body.managedProperty().bind(body.visibleProperty());
        progress.addListener((o,a,b)->{arrow.setRotate(180*b.doubleValue());int radius=theme.get().radius();header.setStyle("-fx-background-radius:"+(b.doubleValue()>0?radius+" "+radius+" 0 0":radius)+";-fx-background-color:"+theme.get().surface()+";");});
        body.setStyle("-fx-background-color:"+theme.get().surface()+";-fx-background-radius:0 0 "+theme.get().radius()+" "+theme.get().radius()+";");
        expanded.addListener((o,a,b)->{if(animation!=null)animation.stop();double end=b?1:0;if(!motion.enabled())progress.set(end);else{animation=new Timeline(new KeyFrame(Duration.millis(Math.max(1,200*Math.abs(end-progress.get())/motion.speed())),new KeyValue(progress,end,Interpolator.EASE_BOTH)));animation.play();}});
        header.setOnAction(e->expanded.set(!expanded.get()));getChildren().setAll(header,body);expanded.set(initiallyExpanded);if(animation!=null)animation.stop();progress.set(initiallyExpanded?1:0);arrow.setRotate(initiallyExpanded?180:0);
    }
    boolean expanded(){return expanded.get();}
}
