package workspace;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.control.Button;
import javafx.scene.control.ToggleButton;
import javafx.stage.Stage;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentLinkedQueue;
import static workspace.StageTenContinuationSmoke.*;

public final class SettingsRegressionSmoke extends Application {
    private static void require(boolean value,String message){if(!value)throw new AssertionError(message);}
    @Override public void start(Stage stage){
        var unexpected=new ConcurrentLinkedQueue<Throwable>();
        Thread.setDefaultUncaughtExceptionHandler((thread,error)->{unexpected.add(error);error.printStackTrace();});
        FxWorkspace app=new FxWorkspace();app.start(stage);
        Thread.ofPlatform().start(()->{try{
            await(()->field(app,"store")!=null&&!((boolean)field(app,"busy")));
            var baseMethod=FxWorkspace.class.getDeclaredMethod("cloudBase");
            baseMethod.setAccessible(true);
            Path base=fx(()->(Path)baseMethod.invoke(app));
            Path path=CloudProfiles.defaultRoot(base,CloudOAuth.Provider.GOOGLE,"settings-fixture");
            WorkspaceStore ws=new WorkspaceStore(path);
            OrbitaProfile.open(path)
                .bind(CloudOAuth.Provider.GOOGLE,"settings-fixture","Тест Google")
                .bind(CloudOAuth.Provider.YANDEX,"linked-fixture","Тест Яндекс")
                .save(path);
            CloudProfiles.link(base,path,CloudOAuth.Provider.YANDEX,"linked-fixture");
            require(CloudProfiles.managed(base,path),"fixture must be a managed cloud profile");
            var install=FxWorkspace.class.getDeclaredMethod("install",FxWorkspace.Session.class);
            install.setAccessible(true);
            fx(()->{
                install.invoke(app,new FxWorkspace.Session(ws,null,List.of()));
                var drives=(Map<CloudOAuth.Provider,CloudDrive>)field(app,"cloudDrives");
                UiAccountCompletionSmoke.show(app,"Настройки");
                UiAccountCompletionSmoke.pulse(stage);
                ((ToggleButton)stage.getScene().lookup("#settings-cloud")).fire();
                UiAccountCompletionSmoke.pulse(stage);
                Button connect=(Button)stage.getScene().lookup("#connect-drive-GOOGLE");
                boolean configured=CloudOAuth.Config.load(CloudOAuth.Provider.GOOGLE,CloudOAuth.Purpose.DRIVE).configured();
                require(connect!=null&&connect.isVisible()==configured&&connect.isDisabled()!=configured,"Incorrect Drive button state");
                if(configured){
                    var consent=new java.util.concurrent.atomic.AtomicBoolean();
                    var dismiss=new javafx.animation.PauseTransition(javafx.util.Duration.millis(250));
                    dismiss.setOnFinished(e->{
                        for(var window:List.copyOf(javafx.stage.Window.getWindows())){
                            if(window==stage||!window.isShowing())continue;
                            if(window.getScene().getRoot() instanceof javafx.scene.control.DialogPane pane){
                                consent.set(pane.getContentText()!=null&&pane.getContentText().contains("доступ к файлам диска"));
                                ((Button)pane.lookupButton(javafx.scene.control.ButtonType.CANCEL)).fire();
                            }else window.hide();
                        }
                    });
                    dismiss.play();connect.fire();dismiss.stop();
                    require(consent.get(),"Google Drive did not reach browser consent");
                    System.out.println("PASS Google Drive settings button reaches consent before browser");
                }
                for(var provider:CloudOAuth.Provider.values())drives.put(provider,new CloudDrive(
                    CloudOAuth.Config.load(provider,CloudOAuth.Purpose.DRIVE),
                    new CloudOAuth.Token("fixture-only","",Long.MAX_VALUE,"")));
                var update=FxWorkspace.class.getDeclaredMethod("refreshCloudLabels");update.setAccessible(true);update.invoke(app);
                UiAccountCompletionSmoke.show(app,"Директории");
                var nav=(Map<String,ToggleButton>)field(app,"nav");
                nav.get("Настройки").fire();
                UiAccountCompletionSmoke.pulse(stage);
                require(stage.getScene().lookup("#settings-search")!=null,"Settings unavailable");
                ((ToggleButton)stage.getScene().lookup("#settings-profile")).fire();
                UiAccountCompletionSmoke.pulse(stage);
                var control=(ToggleButton)stage.getScene().lookup("#manage-YANDEX-linked");
                require(control!=null,"Linked account is absent");
                control.fire();UiAccountCompletionSmoke.pulse(stage);
                require(stage.getScene().getRoot().lookupAll(".button").stream().anyMatch(x->x instanceof Button b&&"Отвязать".equals(b.getText())),"Unlink action absent");
                require(stage.getScene().lookup("#reconnect-GOOGLE-primary")==null,"Connected account shows login");
                var refresh=FxWorkspace.class.getDeclaredMethod("refreshAccountSettings");refresh.setAccessible(true);
                var connected=new java.util.HashMap<>(drives);drives.clear();refresh.invoke(app);
                UiAccountCompletionSmoke.pulse(stage);
                ((ToggleButton)stage.getScene().lookup("#manage-GOOGLE-primary")).fire();
                UiAccountCompletionSmoke.pulse(stage);
                require(stage.getScene().lookup("#reconnect-GOOGLE-primary") instanceof Button,"Missing Google reconnect");
                ((ToggleButton)stage.getScene().lookup("#manage-YANDEX-linked")).fire();
                UiAccountCompletionSmoke.pulse(stage);
                require(stage.getScene().lookup("#reconnect-YANDEX-linked") instanceof Button,"Missing Yandex reconnect");
                drives.putAll(connected);refresh.invoke(app);
                System.out.println("PASS linked provider reconnect only when disconnected");
                System.out.println("PASS first Settings opening with managed linked Google/Yandex profile");
                return null;
            });
            for(var pack:Icons.Pack.values()){
                for(String weight:pack==Icons.Pack.PHOSPHOR?Icons.WEIGHTS:List.of("regular")){
                    fx(()->{
                        Icons.select(pack);Icons.weight(weight);
                        var nav=(Map<String,ToggleButton>)field(app,"nav");
                        nav.get("Директории").fire();UiAccountCompletionSmoke.pulse(stage);
                        nav.get("Настройки").fire();UiAccountCompletionSmoke.pulse(stage);
                        require(stage.getScene().lookup("#settings-search")!=null,"Settings unavailable in "+pack+" "+weight);
                        ((ToggleButton)stage.getScene().lookup("#settings-profile")).fire();
                        UiAccountCompletionSmoke.pulse(stage);
                        var secondary=(ToggleButton)stage.getScene().lookup("#manage-YANDEX-linked");
                        require(secondary!=null,"Linked account absent in "+pack+" "+weight);
                        secondary.fire();UiAccountCompletionSmoke.pulse(stage);
                        ((ToggleButton)stage.getScene().lookup("#settings-cloud")).fire();
                        UiAccountCompletionSmoke.pulse(stage);
                        require(stage.getScene().getRoot().lookupAll(".button").stream().anyMatch(x->x instanceof Button b&&"Отключить диск".equals(b.getText())&&b.isVisible()),"Connected cloud settings absent");
                        System.out.println("PASS settings profile and cloud sections: "+pack+" "+weight);
                        return null;
                    });
                }
            }
            fx(()->{
                require(unexpected.isEmpty(),"Uncaught UI error: "+unexpected.peek());
                app.stop();stage.close();Platform.exit();return null;
            });
        }catch(Throwable ex){ex.printStackTrace();System.exit(1);}});
    }
    public static void main(String[] args){launch(args);}
}
