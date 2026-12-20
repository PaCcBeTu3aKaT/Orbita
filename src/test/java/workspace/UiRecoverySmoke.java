package workspace;

import javafx.application.*;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.*;
import javafx.scene.input.MouseButton;
import javafx.scene.robot.Robot;
import java.lang.reflect.*;
import java.util.concurrent.*;
import java.util.*;
import java.nio.file.*;
import java.util.prefs.Preferences;
import ru.javajournal.core.model.Homework;

public final class UiRecoverySmoke extends Application {
    private static <T>T fx(Callable<T> action)throws Exception{FutureTask<T> t=new FutureTask<>(action);Platform.runLater(t);return t.get(15,TimeUnit.SECONDS);}
    private static Object field(Object o,String n)throws Exception{Field f=o.getClass().getDeclaredField(n);f.setAccessible(true);return f.get(o);}
    private static void invoke(Object o,String name,Class<?> type,Object value)throws Exception{Method m=o.getClass().getDeclaredMethod(name,type);m.setAccessible(true);m.invoke(o,value);}
    private static void require(boolean value,String msg){if(!value)throw new AssertionError(msg);}
    private static void waitFor(Callable<Boolean> action)throws Exception{for(int i=0;i<100;i++){if(fx(action))return;Thread.sleep(100);}throw new AssertionError("Timeout");}
    private static void snapshot(Scene scene,String name)throws Exception{var image=scene.snapshot(null);var out=new java.awt.image.BufferedImage((int)image.getWidth(),(int)image.getHeight(),java.awt.image.BufferedImage.TYPE_INT_RGB);var pixels=image.getPixelReader();for(int y=0;y<out.getHeight();y++)for(int x=0;x<out.getWidth();x++)out.setRGB(x,y,pixels.getArgb(x,y));Path target=Path.of("build/ui-recovery",name+".png");Files.createDirectories(target.getParent());javax.imageio.ImageIO.write(out,"png",target.toFile());}
    private static void pulse(Scene scene){scene.getRoot().applyCss();scene.getRoot().layout();}
    @Override public void start(Stage stage){FxWorkspace app=new FxWorkspace();app.start(stage);Thread.ofPlatform().start(()->{try{
        waitFor(()->field(app,"store")!=null&&!((boolean)field(app,"busy")));
        fx(()->{stage.setMaximized(false);stage.setWidth(1440);stage.setHeight(900);invoke(app,"show",String.class,"Календарь");return null;});Thread.sleep(300);
        for(String density:List.of("Компактная","Просторная","Стандартная","Компактная","Стандартная")){
            fx(()->{Preferences.userNodeForPackage(FxWorkspace.class).put("density",density);invoke(app,"applyDensity",Theme.class,field(app,"theme"));pulse(stage.getScene());VBox page=(VBox)((AcademicView)field(app,"academic")).calendar();double expected=switch(density){case "Компактная"->8;case "Просторная"->16;default->12;};require(Math.abs(page.getSpacing()-expected)<.01,"Density spacing "+density+" = "+page.getSpacing());System.out.println("PASS density "+density+" gap="+page.getSpacing());return null;});
        }
        fx(()->{snapshot(stage.getScene(),"calendar-standard");return null;});
        fx(()->{invoke(app,"show",String.class,"Задания");return null;});Thread.sleep(300);
        ComboBox<?> combo=fx(()->(ComboBox<?>)field(app,"state"));
        fx(()->{pulse(stage.getScene());combo.requestFocus();combo.show();return null;});Thread.sleep(350);
        fx(()->{Node panel=stage.getScene().lookup("#morph-dropdown-surface");require(panel!=null,"No in-scene dropdown");require(panel.getBoundsInParent().getWidth()>=combo.getWidth()-1,"Dropdown too narrow: panel="+panel.getBoundsInParent()+" layout="+panel.getLayoutBounds()+" combo="+combo.getWidth());require(Math.abs(combo.lookup(".arrow").getRotate())>=179,"Arrow didn't rotate");snapshot(stage.getScene(),"task-dropdown");var list=(ListView<?>)panel.lookup(".list-view");require(list!=null,"No selection list");var cell=list.lookupAll(".list-cell").stream().filter(n->n instanceof ListCell<?> c&&!c.isEmpty()&&c.getIndex()==1).findFirst().orElseThrow();var b=cell.localToScreen(cell.getBoundsInLocal());Robot robot=new Robot();robot.mouseMove(b.getCenterX(),b.getCenterY());robot.mouseClick(MouseButton.PRIMARY);return null;});Thread.sleep(400);
        fx(()->{require(!combo.isShowing(),"Selection did not close");require(combo.getSelectionModel().getSelectedIndex()==1,"Selection not applied");require(stage.getScene().lookup("#morph-dropdown-surface")==null,"Overlay retained");System.out.println("PASS dropdown animation and real mouse selection");return null;});
        fx(()->{var profile=stage.getScene().getRoot().lookupAll(".menu-button").stream().filter(n->n instanceof MenuButton m&&m.getPopupSide()==javafx.geometry.Side.TOP).map(n->(MenuButton)n).findFirst().orElseThrow();profile.show();return null;});Thread.sleep(350);
        fx(()->{require(stage.getScene().lookup("#morph-dropdown-surface")!=null,"Profile menu not shown");snapshot(stage.getScene(),"profile-menu");MorphSurface.closeAll(stage.getScene());System.out.println("PASS upward profile menu");return null;});
        fx(()->{invoke(app,"show",String.class,"Настройки");pulse(stage.getScene());ToggleButton profile=(ToggleButton)stage.getScene().lookup("#settings-profile");require(profile!=null,"No account settings entry");profile.fire();return null;});Thread.sleep(300);
        fx(()->{pulse(stage.getScene());var connections=(VBox)field(app,"profileConnectionsPane");
            for(var provider:CloudOAuth.Provider.values()){
                var connect=connections.lookup("#connect-account-"+provider.name());
                require(connect instanceof Button button&&button.isVisible()&&!button.isDisabled()&&button.getText().contains(provider.identity),"Missing connection action for "+provider);
            }
            for(String title:List.of("Академия ТОП","GitHub")){
                require(connections.lookupAll(".account-card").stream().anyMatch(card->card.lookupAll(".label").stream()
                    .anyMatch(node->node instanceof Label label&&title.equals(label.getText()))),"Missing "+title);
            }
            snapshot(stage.getScene(),"profile-settings");Button edit=stage.getScene().getRoot().lookupAll(".button").stream().filter(n->n instanceof Button b&&b.getText().equals("Редактировать профиль")).map(n->(Button)n).findFirst().orElseThrow();int windows=(int)Window.getWindows().stream().filter(Window::isShowing).count();edit.fire();pulse(stage.getScene());require(stage.getScene().lookup("#profile-display-name")!=null,"Profile editor not inline");require(Window.getWindows().stream().filter(Window::isShowing).count()==windows,"Profile opened another window");snapshot(stage.getScene(),"profile-edit");System.out.println("PASS inline profile and four accounts");return null;});
        fx(()->{Field source=FxWorkspace.class.getDeclaredField("source");source.setAccessible(true);var ctor=ru.javajournal.core.api.TopAcademySource.class.getDeclaredConstructor(String.class,com.fasterxml.jackson.databind.JsonNode.class);ctor.setAccessible(true);Object fake=ctor.newInstance("test",CloudOAuth.JSON.createObjectNode());source.set(app,fake);try{var refresh=FxWorkspace.class.getDeclaredMethod("refreshAccountSettings");refresh.setAccessible(true);refresh.invoke(app);pulse(stage.getScene());require(stage.getScene().getRoot().lookupAll(".button").stream().noneMatch(n->n instanceof Button b&&b.getText().equals("Подключить учебный журнал")),"Academy login shown with active session");System.out.println("PASS connected Academy has no login prompt (local test state)");}finally{source.set(app,null);}return null;});
        fx(()->{invoke(app,"show",String.class,"Заметки");return null;});Thread.sleep(300);
        fx(()->{var notes=(VBox)((AcademicView)field(app,"academic")).notes();var search=notes.lookupAll(".text-field").stream().filter(n->n instanceof TextField f&&f.getPromptText().equals("Поиск заметок")).map(n->(TextField)n).findFirst().orElseThrow();search.setText("__no_results_0a94e91__");var mode=(ViewModeSwitch)notes.lookup("#note-view-mode");mode.list.fire();pulse(stage.getScene());return null;});Thread.sleep(350);
        double center=fx(()->{var notes=(VBox)((AcademicView)field(app,"academic")).notes();Node label=notes.lookupAll(".empty-state").stream().filter(Node::isVisible).filter(n->n.localToScene(n.getBoundsInLocal())!=null&&n.getBoundsInLocal().getHeight()>0).findFirst().orElseThrow();snapshot(stage.getScene(),"notes-list-empty");return label.localToScene(label.getBoundsInLocal()).getCenterY();});
        fx(()->{((ViewModeSwitch)stage.getScene().lookup("#note-view-mode")).grid.fire();pulse(stage.getScene());return null;});Thread.sleep(180);
        fx(()->{Node tiles=stage.getScene().lookup("#note-tiles");Node empty=tiles.lookup(".empty-state");double y=empty.localToScene(empty.getBoundsInLocal()).getCenterY();require(Math.abs(center-y)<8,"Empty list and tile centers differ: "+center+" / "+y);snapshot(stage.getScene(),"notes-tiles-empty");System.out.println("PASS note empty-state centering");return null;});
        fx(()->{List<Homework> all=(List<Homework>)field(app,"all");require(!all.isEmpty(),"No demo homework");invoke(app,"detail",Homework.class,all.getFirst());return null;});Thread.sleep(400);
        Stage detail=fx(()->Window.getWindows().stream().filter(w->w!=stage&&w instanceof Stage&&w.isShowing()&&w.getScene().lookup("#task-detail-responsive")!=null).map(w->(Stage)w).findFirst().orElseThrow());
        for(int width:new int[]{720,1400,720}){fx(()->{detail.setWidth(width);detail.setHeight(720);return null;});Thread.sleep(250);fx(()->{pulse(detail.getScene());ResponsiveTaskDetail body=(ResponsiveTaskDetail)detail.getScene().lookup("#task-detail-responsive");require(body.wide()==(width>880),"Responsive detail width="+body.getWidth()+" wide="+body.wide());snapshot(detail.getScene(),"detail-"+width);System.out.println("PASS task detail width="+body.getWidth()+" wide="+body.wide());return null;});}
        fx(()->{require(detail.getScene().lookup("#task-submit")!=null,"Missing disabled submit command");require(detail.getScene().lookup("#task-submit").isDisabled(),"Demo submit enabled");detail.close();return null;});
        fx(()->{Field source=FxWorkspace.class.getDeclaredField("source");source.setAccessible(true);var ctor=ru.javajournal.core.api.TopAcademySource.class.getDeclaredConstructor(String.class,com.fasterxml.jackson.databind.JsonNode.class);ctor.setAccessible(true);source.set(app,ctor.newInstance("test-only",CloudOAuth.JSON.createObjectNode()));
            Homework task=new Homework("42","Python","Контрольная работа","",null,"",ru.javajournal.core.model.HomeworkStatus.pending,null,"");((List<Homework>)field(app,"all")).add(task);invoke(app,"detail",Homework.class,task);return null;});Thread.sleep(300);
        Stage official=fx(()->Window.getWindows().stream().filter(w->w!=stage&&w instanceof Stage&&w.isShowing()&&w.getScene().lookup("#task-submit")!=null).map(w->(Stage)w).findFirst().orElseThrow());
        fx(()->{pulse(official.getScene());Button send=(Button)official.getScene().lookup("#task-submit");require(!send.isDisabled(),"Official submit disabled");send.fire();return null;});Thread.sleep(300);
        Stage form=fx(()->Window.getWindows().stream().filter(w->w!=stage&&w instanceof Stage&&w.isShowing()&&w.getScene().lookup("#submission-responsive")!=null).map(w->(Stage)w).findFirst().orElseThrow());
        for(int width:new int[]{720,1400,720}){fx(()->{form.setWidth(width);form.setHeight(780);return null;});Thread.sleep(200);fx(()->{pulse(form.getScene());var body=(ResponsiveTaskDetail)form.getScene().lookup("#submission-responsive");require(body.wide()==(width>880),"Submission responsive width "+body.getWidth());var minutes=(TextField)form.getScene().lookup("#submission-minutes");
            var hours=(TextField)form.getScene().lookup("#submission-hours");
            require(minutes!=null&&hours!=null&&minutes.getText().isEmpty()&&hours.getText().isEmpty(),"New submission must not invent time spent");
            minutes.setText("5");minutes.fireEvent(new javafx.event.ActionEvent());
            require(minutes.getText().equals("05"),"Minutes not padded");minutes.clear();snapshot(form.getScene(),"submission-"+width);return null;});}
        fx(()->{form.close();official.close();Field source=FxWorkspace.class.getDeclaredField("source");source.setAccessible(true);source.set(app,null);System.out.println("PASS official submission button and responsive draft form (test fixture; no network)");app.stop();stage.close();Platform.exit();return null;});
    }catch(Throwable e){e.printStackTrace();System.exit(1);}});}
    public static void main(String[] args){launch(args);}
}
