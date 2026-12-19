package workspace;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.*;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.shape.Rectangle;
import javafx.stage.Stage;
import java.nio.file.*;
import java.util.concurrent.atomic.*;
import static workspace.StageTenContinuationSmoke.*;

public final class UiAccountCompletionSmoke extends Application {
    static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    static void pulse(Stage s){s.getScene().getRoot().applyCss();s.getScene().getRoot().layout();}
    static Rectangle clip(Stage s){return (Rectangle)s.getScene().lookup("#morph-dropdown-surface").getClip();}
    static void shot(Stage s,String name)throws Exception{
        Files.createDirectories(Path.of("build/ui-account-completion"));
        var image=s.getScene().snapshot(null);var out=new java.awt.image.BufferedImage((int)image.getWidth(),(int)image.getHeight(),java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for(int y=0;y<out.getHeight();y++)for(int x=0;x<out.getWidth();x++)out.setRGB(x,y,image.getPixelReader().getArgb(x,y));
        javax.imageio.ImageIO.write(out,"png",Path.of("build/ui-account-completion",name+".png").toFile());
    }
    static void show(FxWorkspace app,String name)throws Exception{var m=FxWorkspace.class.getDeclaredMethod("show",String.class);m.setAccessible(true);m.invoke(app,name);}
    static Button findButton(Parent root,String text){return root.lookupAll(".button").stream().filter(n->n instanceof Button b&&b.getText().equals(text)).map(n->(Button)n).findFirst().orElseThrow();}
    @Override public void start(Stage stage){
        FxWorkspace app=new FxWorkspace();app.start(stage);
        Thread.ofPlatform().start(()->{try{
            await(()->field(app,"store")!=null&&!((boolean)field(app,"busy")));
            AtomicReference<ComboBox<String>> combo=new AtomicReference<>();AtomicReference<Button> neighbour=new AtomicReference<>();AtomicReference<Bounds> original=new AtomicReference<>();AtomicReference<Pane> fixture=new AtomicReference<>();
            fx(()->{stage.setMaximized(false);stage.setWidth(1000);stage.setHeight(700);show(app,"Настройки");pulse(stage);return null;});Thread.sleep(500);
            fx(()->{
                // Place a real narrow ComboBox in a separate fixture on the real scene root.
                Pane root=(Pane)stage.getScene().getRoot();Pane p=new Pane();p.setManaged(false);p.setViewOrder(-9000);p.resizeRelocate(30,80,560,400);p.setStyle("-fx-background-color:-jw-bg;");root.getChildren().add(p);fixture.set(p);
                ComboBox<String> c=new ComboBox<>();c.getItems().addAll("Коротко","Расширенная настройка с длинным названием","Ещё один параметр");c.getSelectionModel().selectFirst();c.setManaged(false);c.resizeRelocate(20,25,120,34);p.getChildren().add(c);
                Button b=new Button("Соседняя кнопка");b.setManaged(false);b.resizeRelocate(146,25,145,34);p.getChildren().add(b);combo.set(c);neighbour.set(b);
                var motion=(MotionEngine)field(app,"animations");motion.configure(true,.5);MorphComboSkin.install(c,()->Theme.GRAPHITE,motion);pulse(stage);original.set(b.localToScene(b.getLayoutBounds()));c.requestFocus();shot(stage,"01-closed");c.show();check(Math.abs(clip(stage).getWidth()-c.getWidth())<1,"initial width differs from anchor");return null;
            });Thread.sleep(150);
            fx(()->{var c=combo.get();var r=clip(stage);check(r.getWidth()>c.getWidth()+1&&r.getWidth()<stage.getScene().lookup("#morph-dropdown-surface").getLayoutBounds().getWidth()-1,"width did not animate: "+r.getWidth());check(r.getHeight()>0,"height did not animate");check(original.get().equals(neighbour.get().localToScene(neighbour.get().getLayoutBounds())),"neighbour moved");check(stage.getScene().lookup("#morph-header-right").isVisible(),"right wing absent");shot(stage,"02-opening");return null;});Thread.sleep(500);
            fx(()->{var c=combo.get();var right=stage.getScene().lookup("#morph-header-right");check(clip(stage).getWidth()>c.getWidth()+70,"final width too small");check(right.localToScene(right.getBoundsInLocal()).intersects(original.get()),"header not covering neighbour");var arrow=stage.getScene().lookup("#morph-expanded-arrow");check(arrow!=null&&arrow.isVisible()&&arrow.localToScene(arrow.getBoundsInLocal()).getCenterX()>right.localToScene(right.getBoundsInLocal()).getMinX(),"arrow did not move to expanded header");check(original.get().equals(neighbour.get().localToScene(neighbour.get().getLayoutBounds())),"neighbour moved when open");shot(stage,"03-open");c.hide();return null;});Thread.sleep(130);
            fx(()->{check(clip(stage).getWidth()>combo.get().getWidth()&&clip(stage).getWidth()<stage.getScene().lookup("#morph-dropdown-surface").getLayoutBounds().getWidth(),"reverse width animation");shot(stage,"04-closing");return null;});Thread.sleep(500);
            fx(()->{check(stage.getScene().lookup("#morph-dropdown-surface")==null,"morph not removed");Pane root=(Pane)stage.getScene().getRoot();ComboBox<String> c=combo.get();fixture.get().relocate(root.getWidth()-155,80);c.requestFocus();c.show();return null;});Thread.sleep(500);
            fx(()->{check(stage.getScene().lookup("#morph-header-left").isVisible(),"right-edge menu should expand to the left");shot(stage,"05-left-expansion");MorphSurface.closeAll(stage.getScene());((Pane)stage.getScene().getRoot()).getChildren().remove(fixture.get());return null;});
            System.out.println("PASS two-axis morph, right and left header, overlap, reverse, stationary neighbours");
            // Search result jumps back to a real setting, not a duplicate.
            fx(()->{show(app,"Настройки");pulse(stage);TextField search=(TextField)stage.getScene().lookup("#settings-search");search.setText("Плотность");pulse(stage);var results=stage.getScene().getRoot().lookupAll(".settings-result");check(!results.isEmpty(),"no searchable results");((Button)results.iterator().next()).fire();pulse(stage);check(search.getText().isEmpty(),"search result didn't navigate");check(stage.getScene().lookup("#workspace-density")!=null,"real density control missing");shot(stage,"06-settings");return null;});
            fx(()->{((ToggleButton)stage.getScene().lookup("#settings-profile")).fire();pulse(stage);check(findButton(stage.getScene().getRoot(),"Подключить учебный журнал")!=null||field(app,"source")!=null,"journal action missing");return null;});Thread.sleep(150);fx(()->{pulse(stage);shot(stage,"07-profile");((ToggleButton)stage.getScene().lookup("#settings-cloud")).fire();pulse(stage);return null;});Thread.sleep(150);fx(()->{pulse(stage);check(findButton(stage.getScene().getRoot(),"Отключить диск").isDisabled(),"disconnected drive action enabled");var nav=(ScrollPane)stage.getScene().lookup("#settings-navigation-scroll");check(!nav.isVisible()||nav.getWidth()>=150,"settings sidebar collapsed: "+nav.getWidth());shot(stage,"08-cloud");return null;});
            System.out.println("PASS settings navigation, matched real control, separated profile/storage, disabled disconnected actions");
            // Test credential-selection UI with callbacks instead of transmitting any credentials.
            fx(()->{
                AtomicReference<LoginView.Credentials> creds=new AtomicReference<>();AtomicReference<Boolean> visitor=new AtomicReference<>();AtomicBoolean cancelled=new AtomicBoolean();
                LoginView view=new LoginView(true,false,false,creds::set,c->{},visitor::set,()->cancelled.set(true));
                Pane root=(Pane)stage.getScene().getRoot();StackPane overlay=new StackPane(view);overlay.setManaged(false);overlay.setViewOrder(-8000);overlay.setStyle("-fx-background-color:-jw-side;");overlay.resizeRelocate(0,0,root.getWidth(),root.getHeight());root.getChildren().add(overlay);pulse(stage);shot(stage,"09-login-choices");
                ((RadioButton)view.lookup("#login-public")).fire();((Button)view.lookup("#login-local")).fire();check(Boolean.TRUE.equals(visitor.get()),"guest local flag lost");
                view.offerAutomaticLogin("Google Диск");
                check(view.lookup("#login-automatic")==null,"guest offered automatic enrollment");
                ((Button)view.lookup("#login-academy")).fire();check(((CheckBox)view.lookup("#login-remember")).isDisabled(),"public remember enabled");
                ((TextField)view.lookup("#login-username")).setText("fixture-user");((PasswordField)view.lookup("#login-password")).setText("fixture-password");
                ((ToggleButton)view.lookup("#login-reveal-password")).fire();check(view.lookup("#login-password-visible").isVisible(),"reveal failed");
                ((Button)view.lookup("#login-submit")).fire();check(creds.get()!=null&&creds.get().shared()&&!creds.get().remember()&&!creds.get().automatic(),"credential routing");check(((TextField)view.lookup("#login-password-visible")).getText().isEmpty(),"visible secret not cleared");
                view.pending("Тест авторизации",true);((Button)view.lookup("#login-cancel")).fire();check(cancelled.get(),"cancel callback");view.fail("Тест: неверный пароль");check(((Label)view.lookup("#login-status")).getText().contains("неверный"),"inline error missing");check(((TextField)view.lookup("#login-username")).getText().equals("fixture-user"),"username lost on failure");shot(stage,"10-login-inline-error");
                root.getChildren().remove(overlay);
                var personal=new LoginView(false,false,true,creds::set,c->{},visitor::set,()->{});
                personal.offerAutomaticLogin("Google Диск");
                CheckBox auto=(CheckBox)personal.lookup("#login-automatic");
                check(auto!=null&&auto.isSelected(),"cloud automatic login must be enabled by default");
                CheckBox remember=(CheckBox)personal.lookup("#login-remember");
                remember.setSelected(false);
                check(!auto.isDisabled()&&auto.isSelected(),"cloud login must not require local Windows storage");
                auto.fire();check(!auto.isSelected(),"cloud login opt-out");
                return null;});
            System.out.println("PASS login provider choices, guest, password reveal/clear, cancellation, inline errors");
            fx(()->{NoteEditor ed=new NoteEditor("A [orbita:note/first] B [orbita:note/second]","",()->{});check("first".equals(ed.linkedNoteAt(jfx.incubator.scene.control.richtext.TextPos.ofLeading(0,5))),"first link");check("second".equals(ed.linkedNoteAt(jfx.incubator.scene.control.richtext.TextPos.ofLeading(0,31))),"second link");check(ed.linkedNoteAt(jfx.incubator.scene.control.richtext.TextPos.ZERO)==null,"unrelated text resolves link");return null;});
            Path base=Files.createTempDirectory("orbita-account-fixture-");try{Path profile=CloudProfiles.defaultRoot(base,CloudOAuth.Provider.GOOGLE,"first");new WorkspaceStore(profile);OrbitaProfile.open(profile).bind(CloudOAuth.Provider.GOOGLE,"first","Первый").bind(CloudOAuth.Provider.YANDEX,"second","Второй").save(profile);CloudProfiles.link(base,profile,CloudOAuth.Provider.YANDEX,"second");check(CloudProfiles.resolve(base,CloudOAuth.Provider.YANDEX,"second").equals(profile),"secondary mapping");CloudProfiles.unlink(base,profile,CloudOAuth.Provider.YANDEX,"second");check(!CloudProfiles.resolve(base,CloudOAuth.Provider.YANDEX,"second").equals(profile)&&OrbitaProfile.open(profile).accounts().size()==1,"unlink");check(Files.isDirectory(profile),"profile was removed");}finally{PreviewProcess.removeTree(base);}
            System.out.println("PASS exact note link resolution and secondary account unlink without data deletion");
            fx(()->{
                var profileField=FxWorkspace.class.getDeclaredField("profileInfo");
                profileField.setAccessible(true);
                var previous=(OrbitaProfile)profileField.get(app);
                try{
                    var ws=(WorkspaceStore)field(app,"store");
                    var linked=OrbitaProfile.open(ws.root)
                        .bind(CloudOAuth.Provider.GOOGLE,"fixture-1","Тест Google")
                        .bind(CloudOAuth.Provider.YANDEX,"fixture-2","Тест Яндекс");
                    profileField.set(app,linked);
                    show(app,"Настройки");pulse(stage);
                    ((ToggleButton)stage.getScene().lookup("#settings-profile")).fire();pulse(stage);
                    var primary=(ToggleButton)stage.getScene().lookup("#manage-GOOGLE-primary");
                    var secondary=(ToggleButton)stage.getScene().lookup("#manage-YANDEX-linked");
                    check(primary!=null&&secondary!=null,"linked profile settings");
                    primary.fire();pulse(stage);
                    secondary.fire();pulse(stage);
                    shot(stage,"15-linked-profile");
                }finally{
                    profileField.set(app,previous);
                    show(app,"Директории");
                }
                return null;
            });
            System.out.println("PASS settings open with linked Google and Yandex fixture");

            fx(()->{
                check(AcademicView.markdownTable("А\tБ\n1|2").equals("\n| А | Б |\n| --- | --- |\n| 1\\|2 |  |\n"),"table escaping");
                for(var provider:CloudOAuth.Provider.values())for(boolean disk:new boolean[]{false,true}){
                    var logo=ServiceMarks.mark(provider,disk,24);
                    check(logo instanceof Pane pane?!pane.getChildren().isEmpty():!((javafx.scene.image.ImageView)logo).getImage().isError(),"provider mark");
                }
                show(app,"Директории");pulse(stage);
                var motion=(MotionEngine)field(app,"animations");motion.configure(false,1);
                Pane root=(Pane)stage.getScene().getRoot();
                var menu=new MenuButton("Фильтр");var columns=new Menu("Колонки");
                for(String label:new String[]{"Дата изменения","Тип","Размер"}){var item=new CheckMenuItem(label);item.setSelected(true);columns.getItems().add(item);}
                menu.getItems().addAll(columns,new SeparatorMenuItem(),new MenuItem("Все файлы"));
                menu.setManaged(false);menu.resizeRelocate(240,110,142,36);root.getChildren().add(menu);
                MorphMenuSkin.install(menu,()->Theme.GRAPHITE,motion);pulse(stage);menu.show();pulse(stage);
                ((Button)root.lookupAll(".morph-menu-entry").stream().filter(n->n.getUserData()==columns).findFirst().orElseThrow()).fire();
                pulse(stage);pulse(stage);
                ScrollPane sc=(ScrollPane)root.lookup(".morph-menu-scroll");
                double gap=sc.getViewportBounds().getHeight()-sc.getContent().getLayoutBounds().getHeight();
                shot(stage,"13-columns");
                check(gap>=-1&&gap<12,"unexpected menu gap "+gap);
                menu.hide();root.getChildren().remove(menu);return null;
            });
            System.out.println("PASS provider logos, Markdown table, three nested choices without scrolling or excess space");
            Path sample=Files.createTempDirectory("orbita-choice");
            try{
                Files.writeString(sample.resolve("first.txt"),"1");Files.writeString(sample.resolve("second.txt"),"2");
                fx(()->{
                    TextField hour=new TextField(),minute=new TextField();
                    FxWorkspace.timeField(hour,"2","hours");FxWorkspace.timeField(minute,"0","minutes");
                    check(hour.getText().equals("02")&&minute.getText().equals("00"),"duration format");
                    TextField emptyHour=new TextField(),emptyMinute=new TextField();
                    FxWorkspace.timeField(emptyHour,"","submission-hours");FxWorkspace.timeField(emptyMinute,"","submission-minutes");
                    check(emptyHour.getText().isEmpty()&&emptyMinute.getText().isEmpty(),"new submission must have empty time");
                    emptyHour.fireEvent(new javafx.event.ActionEvent());
                    check(emptyHour.getText().isEmpty(),"empty duration must remain empty");
                    hour.clear();hour.fireEvent(new javafx.event.ActionEvent());
                    check(hour.getText().isEmpty(),"cleared duration must remain empty");
                    var timer=new javafx.animation.Timeline();
                    timer.getKeyFrames().add(new javafx.animation.KeyFrame(javafx.util.Duration.millis(120),e->{
                        for(var window:java.util.List.copyOf(javafx.stage.Window.getWindows())){
                            if(window.getScene()==null||!(window.getScene().getRoot() instanceof DialogPane pane))continue;
                            if(pane.lookup("#orbita-file-list") instanceof ListView<?> files&&files.getItems().size()==2){
                                files.getSelectionModel().selectAll();
                                try{shot((Stage)window,"14-files");}catch(Exception ex){throw new RuntimeException(ex);}
                                ((Button)pane.lookupButton(pane.getButtonTypes().getFirst())).fire();return;
                            }
                        }
                    }));
                    timer.setCycleCount(35);timer.setOnFinished(e->javafx.stage.Window.getWindows().stream().filter(w->w!=stage&&w instanceof Stage).findFirst().ifPresent(javafx.stage.Window::hide));timer.play();
                    try{
                        var result=OrbitaFiles.choose(sample,sample,d->{d.initOwner(stage);d.getDialogPane().setStyle(Theme.GRAPHITE.css());d.getDialogPane().getStylesheets().add(getClass().getResource("jw.css").toExternalForm());});
                        check(result.size()==2&&result.contains(sample.resolve("first.txt")),"picker result");
                    }finally{timer.stop();}
                    return null;
                });
            }finally{PreviewProcess.removeTree(sample);}
            System.out.println("PASS formatted duration and two files selected through Orbita picker");
            fx(()->{
                var note=new NoteEditor("пример","",()->{});
                note.select(jfx.incubator.scene.control.richtext.TextPos.ZERO);
                note.prefix("☐ ");
                check(note.getSelection().getCaret().offset()==2,"caret after marker");
                note.toggleTask(0);
                check(note.getText().equals("☑ пример"),"check item");
                var again=new NoteEditor(note.getText(),note.rich(),()->{});
                again.toggleTask(0);
                check(again.getText().equals("☐ пример"),"uncheck restored item");
                return null;
            });
            Path pdf=Files.createTempFile("orbita-preview-metrics-",".pdf");
            try(var in=UiAccountCompletionSmoke.class.getResourceAsStream("/workspace/examples/example.pdf")){Files.copy(in,pdf,StandardCopyOption.REPLACE_EXISTING);}
            try{
                fx(()->{var m=FxWorkspace.class.getDeclaredMethod("previewPath",Path.class,String.class,boolean.class);m.setAccessible(true);m.invoke(app,pdf,"",true);return null;});
                await(()->{
                    var d=(Dialog<?>)field(app,"quickDialog");
                    return d!=null&&d.isShowing()&&d.getDialogPane().getContent() instanceof PagedPreviewView
                        &&PerformanceMetrics.summary(PerformancePolicy.mode()).contains("Размещение в окне:");
                });
                fx(()->{var d=(Dialog<?>)field(app,"quickDialog");d.close();return null;});
                check(!PerformanceMetrics.summary(PerformancePolicy.mode()).contains("Последнее открытие PDF: нет замера"),"PDF real preview timing");
                System.out.println("PASS real PDF preview publishes preparation and placement timings");
            }finally{Files.deleteIfExists(pdf);}
            fx(()->{app.stop();stage.close();return null;});Platform.exit();
        }catch(Throwable failure){failure.printStackTrace();System.exit(1);}});
    }
}
