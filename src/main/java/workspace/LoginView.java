package workspace;

import javafx.geometry.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import java.util.function.Consumer;

/** Provider selection and credential entry are separate, with persistent inline status. */
final class LoginView extends VBox {
    record Credentials(String username,String password,boolean shared,boolean remember,boolean automatic){
        @Override public String toString(){return "Academy login [redacted]";}
    }
    private final CheckBox automatic=new CheckBox();
    record CloudChoice(CloudOAuth.Provider provider,boolean shared,boolean restore){}
    private final VBox choices=new VBox(9),academyForm=new VBox(9);
    private final RadioButton personal=new RadioButton("Личный компьютер"),shared=new RadioButton("Общий компьютер");
    private final TextField user=new TextField(),visibleSecret=new TextField();
    private final PasswordField secret=new PasswordField();
    private final CheckBox remember=new CheckBox("Запомнить вход на этом компьютере"),restore=new CheckBox("Восстановить профиль с облачного диска");
    private final Label status=new Label();
    private final Button submit=button("Войти в Академию ТОП","login-submit"),back=button("Другой способ входа","login-back"),cancel=button("Отменить авторизацию","login-cancel");
    private final VBox interactive=new VBox(12);
    private boolean pending;
    void offerAutomaticLogin(String disk){
        if(shared.isSelected()||disk==null||disk.isBlank()||academyForm.getChildren().contains(automatic))return;
        automatic.setId("login-automatic");
        automatic.setText("Автоматически входить в Академию через облачный профиль");
        automatic.setSelected(true);
        automatic.setWrapText(true);
        automatic.disableProperty().bind(shared.selectedProperty());
        automatic.disabledProperty().addListener((o,old,disabled)->{if(disabled)automatic.setSelected(false);});
        Label explanation=label("Логин и пароль журнала сохранятся на "+disk+" в закрытой системной папке. Орбита автоматически восстановит истёкшую сессию. Не предоставляйте доступ к этой папке другим людям.","muted");
        explanation.setWrapText(true);
        academyForm.getChildren().add(academyForm.getChildren().indexOf(submit),new VBox(4,automatic,explanation));
    }
    LoginView(boolean welcome,boolean currentShared,boolean locked,Consumer<Credentials> academy,Consumer<CloudChoice> cloud,Consumer<Boolean> local,Runnable cancellation){
        super(16);setId("login-view");setMaxWidth(470);setMaxHeight(Region.USE_PREF_SIZE);setFillWidth(true);setAlignment(Pos.CENTER_LEFT);setPadding(new Insets(24));getStyleClass().add("login-card");
        var image=new javafx.scene.image.ImageView(new javafx.scene.image.Image(getClass().getResource("brand/sovietwave-128.png").toExternalForm(),60,60,true,true));
        Label heading=label(welcome?"Добро пожаловать в Орбиту":"Подключение Академии ТОП","heading");
        HBox brand=new HBox(12,image,heading);brand.setAlignment(Pos.CENTER_LEFT);
        ToggleGroup type=new ToggleGroup();personal.setToggleGroup(type);shared.setToggleGroup(type);
        personal.setId("login-personal");shared.setId("login-public");type.selectToggle(currentShared?shared:personal);personal.setDisable(locked);shared.setDisable(locked);
        FlowPane typeRow=new FlowPane(12,8,personal,shared);
        Label privacy=label("Вход сохраняется на этом компьютере только с вашего разрешения.","muted");
        shared.selectedProperty().addListener((o,a,b)->privacy.setText(b?"Общий компьютер: вход не сохраняется. При выходе можно удалить локальные файлы.":"Личный компьютер: можно сохранить защищённую сессию."));
        if(currentShared)privacy.setText("Общий компьютер: вход не сохраняется.");
        Button academyChoice=button("Войти через Академию ТОП","login-academy");
        academyChoice.getStyleClass().add("primary");academyChoice.setGraphic(Icons.icon("graduation-cap"));
        Button google=button("Войти через Google","login-google"),yandex=button("Войти через Яндекс ID","login-yandex");
        google.getStyleClass().add("provider-login");yandex.getStyleClass().add("provider-login");
        google.setGraphic(ServiceMarks.mark(CloudOAuth.Provider.GOOGLE,false,21));yandex.setGraphic(ServiceMarks.mark(CloudOAuth.Provider.YANDEX,false,21));
        Button localChoice=button("Продолжить без аккаунта","login-local");
        for(var b:java.util.List.of(google,yandex))b.setStyle("-fx-alignment:CENTER;");
        restore.setSelected(true);
        choices.getChildren().addAll(google,yandex,restore,label("Орбита найдёт ваши настройки и заметки на диске. Для этого браузер запросит разрешение.","muted"),academyChoice,new Separator(),localChoice,label("Без аккаунта файлы останутся только на этом компьютере.","muted"));
        restore.setWrapText(true);restore.setId("login-restore");
        restore.setTooltip(new Tooltip("При входе будет запрошен отдельный доступ к диску. Локальные данные не заменяются автоматически."));
        user.setId("login-username");secret.setId("login-password");visibleSecret.setId("login-password-visible");user.setPromptText("Логин электронного журнала");secret.setPromptText("Пароль");visibleSecret.setPromptText("Пароль");
        visibleSecret.textProperty().bindBidirectional(secret.textProperty());visibleSecret.setVisible(false);visibleSecret.setManaged(false);
        StackPane password=new StackPane(secret,visibleSecret);password.setMinWidth(0);HBox.setHgrow(password,Priority.ALWAYS);
        ToggleButton reveal=new ToggleButton("Показать");reveal.setId("login-reveal-password");reveal.setOnAction(e->{boolean show=reveal.isSelected();visibleSecret.setVisible(show);visibleSecret.setManaged(show);secret.setVisible(!show);secret.setManaged(!show);reveal.setText(show?"Скрыть":"Показать");(show?visibleSecret:secret).requestFocus();});
        remember.setId("login-remember");remember.setWrapText(true);remember.setSelected(GitHubSessionStore.supported()&&!currentShared);
        remember.disableProperty().bind(shared.selectedProperty().or(new javafx.beans.property.SimpleBooleanProperty(!GitHubSessionStore.supported())));
        shared.selectedProperty().addListener((o,a,b)->{if(b)remember.setSelected(false);});
        if(!GitHubSessionStore.supported())remember.setTooltip(new Tooltip("Защищённое хранилище устройства недоступно"));
        submit.getStyleClass().add("primary");submit.disableProperty().bind(user.textProperty().isEmpty().or(secret.textProperty().isEmpty()));
        academyForm.getChildren().addAll(label("Вход по данным электронного журнала","section-title"),label("Логин",null),user,label("Пароль",null),new HBox(6,password,reveal),remember,submit);
        if(welcome)academyForm.getChildren().add(back);
        academyChoice.setOnAction(e->{clearStatus();showAcademy(true);user.requestFocus();});
        back.setOnAction(e->{secret.clear();clearStatus();showAcademy(false);});
        submit.setOnAction(e->{if(pending||user.getText().isBlank()||secret.getText().isEmpty())return;String value=secret.getText();secret.clear();reveal.setSelected(false);reveal.getOnAction().handle(e);academy.accept(new Credentials(user.getText().strip(),value,shared.isSelected(),remember.isSelected(),automatic.isSelected()&&!automatic.isDisabled()&&!shared.isSelected()));});
        user.setOnAction(e->secret.requestFocus());secret.setOnAction(e->submit.fire());visibleSecret.setOnAction(e->submit.fire());
        google.setOnAction(e->chooseCloud(CloudOAuth.Provider.GOOGLE,cloud));yandex.setOnAction(e->chooseCloud(CloudOAuth.Provider.YANDEX,cloud));
        localChoice.setOnAction(e->{clearStatus();local.accept(shared.isSelected());});
        interactive.getChildren().addAll(typeRow,privacy,choices,academyForm);
        status.setId("login-status");status.setWrapText(true);status.setVisible(false);status.setManaged(false);
        cancel.setVisible(false);cancel.setManaged(false);cancel.setOnAction(e->{cancellation.run();cancel.setDisable(true);status.setText("Отмена авторизации…");});
        getChildren().addAll(brand,interactive,status,cancel);showAcademy(!welcome);
    }
    private void chooseCloud(CloudOAuth.Provider p,Consumer<CloudChoice> callback){
        callback.accept(new CloudChoice(p,shared.isSelected(),restore.isSelected()));
    }
    private void showAcademy(boolean shown){choices.setManaged(!shown);choices.setVisible(!shown);academyForm.setManaged(shown);academyForm.setVisible(shown);}
    void pending(String message,boolean cancellable){pending=true;interactive.setDisable(true);status.setText(message);status.setVisible(true);status.setManaged(true);cancel.setDisable(false);cancel.setVisible(cancellable);cancel.setManaged(cancellable);}
    void fail(String message){pending=false;interactive.setDisable(false);status.setText(message);status.setVisible(true);status.setManaged(true);cancel.setVisible(false);cancel.setManaged(false);}
    private void clearStatus(){status.setVisible(false);status.setManaged(false);}
    private static Button button(String text,String id){Button b=new Button(text);b.setId(id);b.setMaxWidth(Double.MAX_VALUE);b.setWrapText(true);return b;}
    private static Label label(String text,String style){Label l=new Label(text);if(style!=null)l.getStyleClass().add(style);l.setWrapText(true);return l;}
}
