package workspace;
import javafx.animation.*;import javafx.geometry.*;import javafx.scene.control.*;import javafx.scene.layout.*;import javafx.util.Duration;import java.util.function.*;
final class ViewModeSwitch extends StackPane {
    final ToggleButton grid=new ToggleButton("",Icons.icon("layout-grid",18)),list=new ToggleButton("",Icons.icon("list",18));
    private final Region indicator=new Region();private final HBox buttons=new HBox(3,grid,list);private Timeline transition;private final BooleanSupplier motion;
    ViewModeSwitch(boolean tiles,BooleanSupplier motion,Consumer<Boolean> action){this.motion=motion;getStyleClass().addAll("file-view-modes","orbita-view-modes");indicator.getStyleClass().add("view-mode-indicator");indicator.setMouseTransparent(true);indicator.setManaged(false);for(ToggleButton button:new ToggleButton[]{grid,list}){
            button.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            button.setCursor(javafx.scene.Cursor.HAND);
            button.prefWidthProperty().bind(button.prefHeightProperty());
            button.setMinWidth(USE_PREF_SIZE);
        }
        grid.setTooltip(UiLanguage.tooltip("Плитки"));list.setTooltip(UiLanguage.tooltip("Список"));grid.setAccessibleText("Плитки");list.setAccessibleText("Список");grid.setId("mode-grid");list.setId("mode-list");ToggleGroup group=new ToggleGroup();grid.setToggleGroup(group);list.setToggleGroup(group);grid.setSelected(tiles);list.setSelected(!tiles);group.selectedToggleProperty().addListener((o,a,b)->{if(b==null){if(a!=null)a.setSelected(true);return;}update(true);});grid.setOnAction(e->{grid.setSelected(true);action.accept(true);});list.setOnAction(e->{list.setSelected(true);action.accept(false);});buttons.setAlignment(Pos.CENTER);getChildren().setAll(indicator,buttons);setMaxSize(USE_PREF_SIZE,USE_PREF_SIZE);widthProperty().addListener((o,a,b)->update(false));heightProperty().addListener((o,a,b)->update(false));}
    @Override protected void layoutChildren(){super.layoutChildren();buttons.layout();double w=grid.getWidth(),h=grid.getHeight();indicator.resizeRelocate(buttons.getLayoutX()+grid.getLayoutX(),buttons.getLayoutY()+grid.getLayoutY(),w,h);if(transition==null||transition.getStatus()!=Animation.Status.RUNNING)indicator.setTranslateX(list.isSelected()?list.getLayoutX()-grid.getLayoutX():0);}
    private void update(boolean animate){if(transition!=null)transition.stop();double x=list.isSelected()?list.getLayoutX()-grid.getLayoutX():0;if(!animate||!motion.getAsBoolean()){indicator.setTranslateX(x);return;}transition=new Timeline(new KeyFrame(Duration.millis(170),new KeyValue(indicator.translateXProperty(),x,Interpolator.EASE_BOTH)));transition.play();}
}
