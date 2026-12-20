package workspace;

import javafx.beans.value.ChangeListener;
import javafx.collections.ListChangeListener;
import javafx.geometry.*;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.control.SkinBase;
import javafx.scene.input.*;
import javafx.scene.layout.*;
import java.util.*;
import java.util.function.Supplier;

/** The actual MenuButton is the header of an in-scene expandable menu. */
final class MorphMenuSkin extends SkinBase<MenuButton> {
    private MenuButton menu;
    private final Label caption=new Label();
    private final StackPane arrow=new StackPane();
    private final HBox header=new HBox(7);
    private final VBox items=new VBox(2);
    private final ScrollPane scroll=new ScrollPane(items);
    private final MorphSurface surface;
    private final Supplier<Theme> theme;
    private final Deque<Menu> parents=new ArrayDeque<>();
    private final ChangeListener<Boolean> showing=(o,a,b)->{if(b)open();else surfaceClose();};
    private final ListChangeListener<MenuItem> changed=c->{if(getSkinnable().isShowing()){parents.clear();render(getSkinnable().getItems(),null);measure();}};
    private final javafx.event.EventHandler<MouseEvent> click=e->{if(e.getButton()==MouseButton.PRIMARY&&!menu.isDisabled()){menu.requestFocus();toggle();e.consume();}};
    private final javafx.event.EventHandler<KeyEvent> keyboard=e->{if(e.getCode()==KeyCode.SPACE||e.getCode()==KeyCode.ENTER||e.getCode()==KeyCode.DOWN){if(!menu.isShowing()){menu.show();if(e.getCode()==KeyCode.DOWN&&menu.isShowing())focusRow(0);}else if(e.getCode()!=KeyCode.DOWN)menu.hide();else focusRow(0);e.consume();}else if(e.getCode()==KeyCode.ESCAPE){menu.hide();e.consume();}};
    MorphMenuSkin(MenuButton menu,Supplier<Theme> theme,MotionEngine motion){
        super(menu);this.menu=menu;this.theme=theme;surface=new MorphSurface(menu,theme,motion,menu::hide);
        caption.textProperty().bind(menu.textProperty());caption.graphicProperty().bind(menu.graphicProperty());caption.contentDisplayProperty().bind(menu.contentDisplayProperty());caption.graphicTextGapProperty().bind(menu.graphicTextGapProperty());caption.setMinWidth(0);caption.setMaxWidth(Double.MAX_VALUE);caption.setTextOverrun(OverrunStyle.ELLIPSIS);caption.getStyleClass().add("morph-caption");HBox.setHgrow(caption,Priority.ALWAYS);
        arrow.getStyleClass().add("morph-arrow");arrow.setMinSize(14,14);arrow.setPrefSize(14,14);arrow.setMaxSize(14,14);arrow.getChildren().add(Icons.icon("chevron-down",14));header.getChildren().addAll(caption,arrow);header.setAlignment(Pos.CENTER_LEFT);
        if(menu.getStyleClass().contains("breadcrumb-arrow")){
            caption.setManaged(false);caption.setVisible(false);header.setSpacing(0);header.setAlignment(Pos.CENTER);
        }
        header.setMouseTransparent(true);getChildren().add(header);
        scroll.setFitToWidth(true);scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);scroll.getStyleClass().add("morph-menu-scroll");items.getStyleClass().add("morph-menu-items");items.setMinWidth(0);
        items.addEventFilter(KeyEvent.KEY_PRESSED,e->{
            var rows=enabledRows();if(rows.isEmpty())return;
            int current=rows.indexOf(items.getScene().getFocusOwner());
            switch(e.getCode()){
                case DOWN->focusRow(Math.floorMod(current+1,rows.size()));
                case UP->focusRow(current<0?rows.size()-1:Math.floorMod(current-1,rows.size()));
                case HOME->focusRow(0);case END->focusRow(rows.size()-1);
                case LEFT->{if(parents.isEmpty())return;back();focusRow(0);}
                case RIGHT->{if(current<0||!(rows.get(current).getUserData() instanceof Menu))return;rows.get(current).fire();focusRow(0);}
                default->{return;}
            }e.consume();
        });
        menu.showingProperty().addListener(showing);menu.getItems().addListener(changed);menu.addEventFilter(MouseEvent.MOUSE_CLICKED,click);menu.addEventFilter(KeyEvent.KEY_PRESSED,keyboard);if(menu.getPopupSide()==Side.TOP)arrow.setRotate(180);
    }
    private void toggle(){if(menu.isShowing())menu.hide();else menu.show();}
    private List<Button> enabledRows(){return items.getChildren().stream().filter(n->n instanceof Button b&&!b.isDisabled()).map(n->(Button)n).toList();}
    private void focusRow(int index){var rows=enabledRows();if(rows.isEmpty())return;Button b=rows.get(Math.clamp(index,0,rows.size()-1));b.requestFocus();double travel=items.getHeight()-scroll.getViewportBounds().getHeight();if(travel>0)scroll.setVvalue(Math.clamp((b.getLayoutY()-8)/travel,0,1));}
    private void open(){
        parents.clear();render(menu.getItems(),null);
        double width=menu.getStyleClass().contains("profile-menu")&&menu.getWidth()>=200?menu.getWidth():Math.max(menu.getWidth(),Math.min(460,menu.getItems().stream().mapToInt(i->i.getText()==null?0:i.getText().length()).max().orElse(0)*theme.get().fontSize()*.55+60));
        double row=UiDensity.from(menu).popupRow(theme.get().fontSize());
        double height=Math.max(row+12,Math.min(460,menu.getItems().size()*(row+2)+12));
        if(!surface.open(scroll,width,height,menu.getPopupSide()==Side.TOP,arrow))menu.hide();else measure();
    }
    private void measure(){
        if(scroll.getScene()==null)return;
        scroll.applyCss();items.applyCss();
        double width=menu.getStyleClass().contains("profile-menu")&&menu.getWidth()>=200?menu.getWidth():Math.max(menu.getWidth(),Math.min(540,Math.ceil(items.prefWidth(-1))+10));
        width=Math.min(width,scroll.getScene().getWidth()-8);
        double height=Math.ceil(items.prefHeight(Math.max(1,width-6)))+6;
        surface.fitContent(width,height);scroll.setVvalue(0);
    }
    private final List<MenuItem> observed=new ArrayList<>();
    private Menu observedParent;
    private final ChangeListener<Object> rowChanged=(o,a,b)->refreshRows();
    private final ListChangeListener<MenuItem> nestedChanged=c->refreshRows();
    private void refreshRows(){
        if(!menu.isShowing())return;
        Menu parent=parents.peekLast();
        Node focus=items.getScene()==null?null:items.getScene().getFocusOwner();
        boolean within=items.getChildren().contains(focus);
        Object previous=within?focus.getUserData():null;
        render(parent==null?menu.getItems():parent.getItems(),parent);
        measure();
        if(within){
            var rows=enabledRows();
            for(int i=0;i<rows.size();i++)if(rows.get(i).getUserData()==previous){focusRow(i);return;}
            if(rows.isEmpty())menu.requestFocus();else focusRow(0);
        }
    }
    private void unobserve(){
        if(observedParent!=null)observedParent.getItems().removeListener(nestedChanged);
        observedParent=null;
        for(var item:observed){
            item.visibleProperty().removeListener(rowChanged);
            item.textProperty().removeListener(rowChanged);
        }
        observed.clear();
    }
    private void surfaceClose(){unobserve();surface.close();}
    private void back(){parents.pollLast();Menu p=parents.peekLast();render(p==null?menu.getItems():p.getItems(),p);measure();}
    private void render(List<MenuItem> source,Menu parent){
        unobserve();observedParent=parent;
        if(parent!=null)parent.getItems().addListener(nestedChanged);
        for(var item:source){
            observed.add(item);
            item.visibleProperty().addListener(rowChanged);
            item.textProperty().addListener(rowChanged);
        }
        for(Node n:items.getChildren())if(n instanceof Button b){b.graphicProperty().unbind();b.setGraphic(null);b.disableProperty().unbind();}
        items.getChildren().clear();
        if(parent!=null){Button back=new Button("‹ "+UiLanguage.text("Назад"));back.getStyleClass().add("morph-menu-entry");back.setMaxWidth(Double.MAX_VALUE);back.setOnAction(e->{back();focusRow(0);});items.getChildren().add(back);}
        boolean separator=false,hasRow=false;
        for(MenuItem item:source){
            if(!item.isVisible())continue;
            if(item instanceof SeparatorMenuItem){separator=hasRow;continue;}
            if(separator)items.getChildren().add(new Separator());
            separator=false;hasRow=true;
            Button b=new Button(Objects.toString(item.getText(),"")+(item instanceof Menu?"  ›":""));b.setUserData(item);
            if(item instanceof CheckMenuItem||item instanceof RadioMenuItem){
                boolean checked=item instanceof CheckMenuItem c?c.isSelected():((RadioMenuItem)item).isSelected();
                var mark=Icons.icon("check",16);mark.setOpacity(checked?1:0);b.setGraphic(mark);
                b.setAccessibleText(b.getText()+(checked?", выбрано":", не выбрано"));
            }else b.setGraphic(item.getGraphic());
            b.setMaxWidth(Double.MAX_VALUE);b.setMinWidth(0);b.setWrapText(true);b.getStyleClass().add("morph-menu-entry");b.disableProperty().bind(item.disableProperty());
            b.setOnAction(e->{if(item instanceof Menu sub){parents.addLast(sub);render(sub.getItems(),sub);measure();focusRow(0);return;}if(item instanceof CheckMenuItem check)check.setSelected(!check.isSelected());else if(item instanceof RadioMenuItem radio)radio.setSelected(true);menu.hide();menu.requestFocus();item.fire();});items.getChildren().add(b);}
    }
    @Override protected void layoutChildren(double x,double y,double w,double h){header.resizeRelocate(x,y,w,h);}
    @Override protected double computePrefWidth(double h,double top,double right,double bottom,double left){return left+right+header.prefWidth(h);}
    @Override protected double computePrefHeight(double w,double top,double right,double bottom,double left){return top+bottom+Math.max(28,header.prefHeight(w));}
    @Override protected double computeMinWidth(double h,double top,double right,double bottom,double left){return left+right+Math.min(36,header.prefWidth(h));}
    @Override public void dispose(){unobserve();surface.finish();menu.showingProperty().removeListener(showing);menu.getItems().removeListener(changed);menu.removeEventFilter(MouseEvent.MOUSE_CLICKED,click);menu.removeEventFilter(KeyEvent.KEY_PRESSED,keyboard);caption.textProperty().unbind();caption.graphicProperty().unbind();caption.contentDisplayProperty().unbind();caption.graphicTextGapProperty().unbind();super.dispose();}
    static void install(MenuButton menu,Supplier<Theme> theme,MotionEngine motion){if(!(menu.getSkin() instanceof MorphMenuSkin))menu.setSkin(new MorphMenuSkin(menu,theme,motion));}
}
