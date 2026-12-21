package workspace;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.stage.*;
import java.util.concurrent.*;
import java.nio.file.*;

public final class StageNineSmoke extends Application {
    private static <T>T fx(Callable<T> action)throws Exception{var task=new FutureTask<>(action);Platform.runLater(task);return task.get(12,TimeUnit.SECONDS);}
    private static Object field(Object o,String name)throws Exception{var f=o.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(o);}
    private static void waitFor(Callable<Boolean> action)throws Exception{for(int i=0;i<100;i++){if(fx(action))return;Thread.sleep(100);}throw new AssertionError("Timeout");}
    private static Window window(){return Window.getWindows().stream().filter(w->w.isShowing()&&w.getScene()!=null&&w.getScene().lookup("#orbita-packages-list")!=null).findFirst().orElse(null);}
    private static Window versionWindow(){return Window.getWindows().stream().filter(w->w.isShowing()&&w.getScene()!=null&&w.getScene().getRoot().lookupAll(".button").stream().anyMatch(n->n instanceof Button b&&"Закрепить / открепить".equals(b.getText()))).findFirst().orElse(null);}
    private static Button button(Scene s,String title){return (Button)s.getRoot().lookupAll(".button").stream().filter(n->n instanceof Button b&&title.equals(b.getText())).findFirst().orElseThrow();}
    @Override public void start(Stage stage){FxWorkspace app=new FxWorkspace();app.start(stage);Thread.ofPlatform().start(()->{try{
        waitFor(()->field(app,"store")!=null&&!((boolean)field(app,"busy")));
        fx(()->{var show=app.getClass().getDeclaredMethod("show",String.class);show.setAccessible(true);show.invoke(app,"Настройки");stage.getScene().getRoot().applyCss();stage.getScene().getRoot().layout();((TextField)stage.getScene().lookup("#settings-search")).setText("Пакеты и обновления Орбиты");return null;});Thread.sleep(350);
        fx(()->{
            ((TextField)stage.getScene().lookup("#settings-search")).setText("Проверить обновления");
            return null;
        });
        waitFor(()->stage.getScene().getRoot().lookupAll(".button").stream()
            .anyMatch(n->n instanceof Button b&&"Проверить обновления".equals(b.getText())));
        fx(()->{
            button(stage.getScene(),"Проверить обновления").fire();
            if(field(app,"updateCheckThread")!=null||!((java.util.List<?>)field(app,"notifications"))
                    .contains("В демонстрационном режиме проверка обновлений отключена"))
                throw new AssertionError("Demo mode should explain why updates are offline");
            ((TextField)stage.getScene().lookup("#settings-search")).setText("Пакеты и обновления Орбиты");
            return null;
        });
        waitFor(()->stage.getScene().getRoot().lookupAll(".button").stream()
            .anyMatch(n->n instanceof Button b&&"Пакеты и обновления Орбиты".equals(b.getText())));
        System.out.println("PASS manual update feedback in offline demo");
        fx(()->{var b=button(stage.getScene(),"Пакеты и обновления Орбиты");Platform.runLater(b::fire);return null;});
        waitFor(()->window()!=null);
        fx(()->{var w=window();var scene=w.getScene();var list=(ListView<?>)scene.lookup("#orbita-packages-list");
            if(!list.getItems().isEmpty()||!button(scene,"Запустить").isDisabled())throw new AssertionError("Empty catalog should not launch");
            var image=scene.snapshot(null);var out=new java.awt.image.BufferedImage((int)image.getWidth(),(int)image.getHeight(),java.awt.image.BufferedImage.TYPE_INT_RGB);
            var reader=image.getPixelReader();for(int y=0;y<out.getHeight();y++)for(int x=0;x<out.getWidth();x++)out.setRGB(x,y,reader.getArgb(x,y));
            javax.imageio.ImageIO.write(out,"png",Path.of("build/stage-nine-packages.png").toFile());
            ((Stage)w).close();return null;});
        System.out.println("PASS package manager settings, empty catalog, launch disabled");
        waitFor(()->!((boolean)field(app,"busy")));
        Path workspace=fx(()->((WorkspaceStore)field(app,"store")).root);
        Path file=Files.writeString(workspace.resolve("stage-nine-pin.txt"),"pin fixture");
        var history=new VersionStore(workspace);history.save(file,"before");
        fx(()->{var method=app.getClass().getDeclaredMethod("fileVersions",Path.class);method.setAccessible(true);method.invoke(app,file);return null;});
        waitFor(()->versionWindow()!=null);
        fx(()->{button(versionWindow().getScene(),"Закрепить / открепить").fire();return null;});
        for(int i=0;i<100&&!history.list(file).getFirst().pinned();i++)Thread.sleep(100);
        if(!history.list(file).getFirst().pinned())throw new AssertionError("Pin GUI command did not persist");
        System.out.println("PASS version dialog pin action and persistence");
        fx(()->{app.stop();stage.close();return null;});Platform.exit();
    }catch(Throwable e){e.printStackTrace();System.exit(1);}});}
}
