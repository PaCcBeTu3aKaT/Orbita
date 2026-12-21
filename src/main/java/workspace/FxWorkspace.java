package workspace;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.animation.*;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.geometry.*;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.input.*;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.stage.*;
import javafx.util.Duration;
import ru.javajournal.core.api.TopAcademySource;
import ru.javajournal.core.model.*;
import java.io.*;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import java.util.prefs.Preferences;

/** JavaFX presentation. All long-running operations run outside the FX thread. */
public final class FxWorkspace extends Application {
    private final Preferences prefs=Preferences.userNodeForPackage(FxWorkspace.class);
    private final BorderPane root=new BorderPane();
    private final StackPane content=new StackPane();
    private final Label status=UiLanguage.localized(new Label(),"Готово"), account=UiLanguage.localized(new Label(),"Демо-режим"), address=new Label();
    private final ProgressBar activity=new ProgressBar(-1);
    private final TableView<Homework> tasks=new TableView<>();
    private final ListView<FileEntry> files=new ListView<>();
    private final VirtualFileTiles<FileEntry> tiles=new VirtualFileTiles<>();
    private final ScrollPane tileScroll=new ScrollPane(tiles);
    private final StackPane fileView=new StackPane();
    private final Set<Path> tileSelection=new LinkedHashSet<>();
    private final javafx.beans.value.ChangeListener<UiLanguage> taskLocaleListener=(o,a,b)->refreshTaskLocale();
    private final ComboBox<String> subject=new ComboBox<>(), state=new ComboBox<>(), kind=new ComboBox<>();
    private final TextField search=new TextField(), fileSearch=new TextField();
    private final CheckBox rename=UiLanguage.localized(new CheckBox(),"Переименовывать скачанные файлы"), grouping=UiLanguage.localized(new CheckBox(),"Отдельная папка для каждого задания"), motion=UiLanguage.localized(new CheckBox(),"Анимации интерфейса");
    private final List<Homework> all=new ArrayList<>();
    private final Deque<Path> back=new ArrayDeque<>(), forward=new ArrayDeque<>();
    private final Map<String,Node> pages=new LinkedHashMap<>();
    private final Map<String,ToggleButton> nav=new LinkedHashMap<>();
    private final Map<CloudOAuth.Provider,CloudDrive> cloudDrives=new EnumMap<>(CloudOAuth.Provider.class);
    private final Map<CloudOAuth.Provider,Label> cloudLabels=new EnumMap<>(CloudOAuth.Provider.class);
    private boolean externalProfile,skipProfileSettingsSave;private Timeline academyReconnect;
    private PauseTransition academyPollRetry;
    private boolean academyLoginRequired;
    private Thread academyJobThread;
    private AcademicView academic;private boolean offlineProfile; private WorkspaceStore store; private Path current; private TopAcademySource source;
    private final javafx.beans.property.ObjectProperty<Path> downloadProfile=new javafx.beans.property.SimpleObjectProperty<>();private Stage stage; private boolean foreignComputer; private PopupMotion popupMotion; private FxEditor editor;private RepositoryBrowser repositoryBrowser; private Theme theme=Theme.GRAPHITE; private boolean busy, closed, tileMode=true, scanning;
    private DirectoryMonitor monitor;private final java.util.concurrent.atomic.AtomicBoolean watchQueued=new java.util.concurrent.atomic.AtomicBoolean();private final PauseTransition watchDebounce=new PauseTransition(Duration.millis(120));private Object mutationGate=new Object();private boolean scanAgain; private long revision; private String page="Задания"; private final MotionEngine animations=new MotionEngine(); private Timeline refresh; private Timeline backupTimer; private Timeline workSyncTimer; private Thread workSyncThread; private final Map<CloudOAuth.Provider,Label> workSyncLabels=new EnumMap<>(CloudOAuth.Provider.class); private static final Set<Path> BACKUPS=java.util.concurrent.ConcurrentHashMap.newKeySet(); private boolean animateDirectory;private int slideDirection=1; private double motionSpeed=1;
    private List<Path> clipboard=List.of(); private boolean cut;
    private static final javafx.css.PseudoClass CUT=javafx.css.PseudoClass.getPseudoClass("cut");
    private List<FileEntry> lastEntries=List.of();
    private final ComboBox<String> fileSort=new ComboBox<>();
    private final CheckBox descending=UiLanguage.localized(new CheckBox(),"По убыванию");
    private final HBox breadcrumbs=new HBox(2);
    private final Label fileSummary=new Label();
    private OperationHistory operations=new OperationHistory();private List<Path> userTemplates=List.of();private final FilePresentation filePresentation=new FilePresentation();private final DirectoryIndex directoryIndex=new DirectoryIndex();
    private final HBox selectionBar=new HBox(8), tabsBar=new HBox(4);
    private final VBox pinsBox=new VBox(3);
    private final javafx.scene.shape.Rectangle marquee=new javafx.scene.shape.Rectangle();
    private final StackPane tileLayer=new StackPane(tileScroll,marquee);private final javafx.scene.shape.Rectangle listMarquee=new javafx.scene.shape.Rectangle();private final StackPane listLayer=new StackPane(files,listMarquee);private final VBox listSurface=new VBox(4);private final javafx.beans.property.BooleanProperty[] columnVisible={new javafx.beans.property.SimpleBooleanProperty(true),new javafx.beans.property.SimpleBooleanProperty(true),new javafx.beans.property.SimpleBooleanProperty(true),new javafx.beans.property.SimpleBooleanProperty(true)};private Timeline marqueeScroll;private Point2D marqueePointer;private boolean listMarqueeActive;
    private Point2D marqueeOrigin; private Set<Path> marqueeBase=Set.of(); private boolean marqueeToggle, marqueeDragging;
    private Set<Integer> listMarqueeBase=Set.of();private int listMarqueeAnchor=-1;private double listMarqueeOffset;
    private boolean listSelectionBatch;
    private final PauseTransition statusTimer=new PauseTransition(Duration.seconds(4));
    private final List<String> notifications=new ArrayList<>();
    private final Deque<String> technicalQueue=new ArrayDeque<>();private final Label technicalDisplay=new Label();private boolean technicalWasBusy;
    private AcademicNotices topNotices;
    private void installTopControls(){Button toggle=localizedButton("","panel-left",this::toggleSidebar);toggle.setId("sidebar-toggle");toggle.setFocusTraversable(false);toggle.setDefaultButton(false);toggle.setTooltip(new Tooltip("Скрыть / показать панель"));topNotices=new AcademicNotices(()->theme, id->{if(academic!=null)academic.openNotice(id);},id->{if(academic!=null)academic.snoozeNotice(id);},()->{if(academic!=null)academic.remind(null);},id->academic!=null&&academic.noticeActive(id),this::error,animations);Button bell=topNotices.button();if(root.getTop() instanceof HeaderBar bar){Node previous=bar.getLeft();bar.setLeft(row(toggle,previous));bar.setRight(bell);}else{HBox strip=row(toggle,localizedLabel(WorkspaceBrand.TITLE,"muted"),new Region(),bell);HBox.setHgrow(strip.getChildren().get(2),Priority.ALWAYS);root.setTop(strip);}}
    private void academicNotices(List<AcademicStore.Event> due){if(topNotices!=null)topNotices.show(due);}
    private HBox footer;private Button noticeUndo,noticeCancel;private java.util.concurrent.atomic.AtomicBoolean cancellation; private VBox sidebar; private SidebarController sidebarController; private BackgroundAppearance backgroundAppearance; private ContextMenu context;
    private final List<DirectoryTab> directoryTabs=new ArrayList<>(); private final Deque<DirectoryTab> closedTabs=new ArrayDeque<>();private int activeTab;
    private boolean switchingTab, restoringTabs; private ToggleButton fileGridMode,fileListMode; private double tileScale=1; private boolean colorIcons;
    private final ComboBox<String> density=new ComboBox<>();
    private static final class DirectoryTab {Path path; String query=""; final Deque<Path> back=new ArrayDeque<>(),forward=new ArrayDeque<>();List<Path> selection=List.of();DirectoryTab(Path p){path=p;}}
    private Path pendingRename; private Dialog<ButtonType> quickDialog; private Path previewPath;
    private ListView<Path> secondFiles;private Path secondPath;private VBox secondPanel;private SplitPane splitView;
    private final ComboBox<String> tagFilter=new ComboBox<>(); private final ComboBox<String> groupingMode=new ComboBox<>();private final MenuButton groupVisibility=UiLanguage.localized(new MenuButton(),"Группы");private final Set<String> collapsedGroups=new HashSet<>();private List<FileEntry> visibleEntries=List.of();
    private Path selectionAnchor;
    private static List<Path> dragged=List.of(); private static WorkspaceStore dragStore; private static String dragToken; private static final DataFormat JW_DRAG=new DataFormat("application/x-jw-internal-drag");
    private static final List<FxWorkspace> windows=new ArrayList<>();
    private Session initialSession; private Path initialPath; private DirectoryTab initialTab; private boolean extraWindow;
    private final PauseTransition springTimer=new PauseTransition(Duration.millis(500)); private Node springTarget;
    private final ListView<Path> recentFiles=new ListView<>(); private ClipboardHistory clipboardHistory=new ClipboardHistory();
    
    private VBox directoryPage,activePanel;private HBox fileNavigation;private int addressIndex; private boolean rightActive; private final HBox secondAddress=new HBox(2); private VirtualFileTiles<FileEntry> secondTiles; private ScrollPane secondScroll; private StackPane secondBody;
    private String secondQuery=""; private List<Path> secondSelection=List.of(); private Deque<Path> secondBack=new ArrayDeque<>(),secondForward=new ArrayDeque<>(); private List<FileEntry> secondEntries=List.of();private boolean secondScanning;
    private final TextField addressInput=new TextField(); private StackPane addressStack;
    private boolean newFileRename;private Runnable commitInline;private TextArea inlineInput;
    private final javafx.beans.property.DoubleProperty controlHeight=new javafx.beans.property.SimpleDoubleProperty(36);
    private static final javafx.css.PseudoClass DROP=javafx.css.PseudoClass.getPseudoClass("drop-target");
    record FileEntry(Path path,boolean folder,long size,long modified,String name,String sortExtension) implements FileBrowserUi.Item {FileEntry(Path path,boolean folder,long size,long modified){this(path,folder,size,modified,path.getFileName().toString(),extension(path).toLowerCase(Locale.ROOT));}}
    record Session(WorkspaceStore store,TopAcademySource source,List<Homework> tasks,boolean offline){Session(WorkspaceStore store,TopAcademySource source,List<Homework> tasks){this(store,source,tasks,false);}}
    @Override public void start(Stage primary) {
        stage=primary;PerformancePolicy.initialize(prefs);filePresentation.configure();windows.add(this);stage.addEventHandler(WindowEvent.WINDOW_HIDDEN,e->stop());
        if(Platform.isSupported(javafx.application.ConditionalFeature.EXTENDED_WINDOW)){stage.initStyle(StageStyle.EXTENDED);HeaderBar bar=new HeaderBar();bar.getStyleClass().add("window-header");Label title=localizedLabel(WorkspaceBrand.TITLE,"muted");HeaderBar.setDragType(title,HeaderDragType.DRAGGABLE);HeaderBar.setMargin(title,new Insets(0,0,0,14));bar.setLeft(title);HeaderBar.setSystemButtonHeight(stage,34);bar.setMinHeight(34);bar.setPrefHeight(34);bar.setMaxHeight(34);root.setTop(bar);}
        AppearanceFonts.load();
        if(windows.size()==1){try{Icons.select(Icons.Pack.valueOf(prefs.get("iconPack","LUCIDE")));}catch(IllegalArgumentException ignored){Icons.select(Icons.Pack.LUCIDE);}Icons.weight(prefs.get("iconWeight","regular"));}
        try{theme=Theme.parse(prefs.get("theme",Theme.GRAPHITE.json()));if(!prefs.getBoolean("font14.v5",false)){Theme old=theme;if(old.fontSize()==16){theme=BuiltInThemes.ALL.stream().filter(t->t.name().equals(old.name())&&t.background().equals(old.background())&&t.sidebar().equals(old.sidebar())&&t.surface().equals(old.surface())&&t.text().equals(old.text())&&t.muted().equals(old.muted())&&t.accent().equals(old.accent())&&t.radius()==old.radius()).findFirst().orElse(old);}prefs.put("theme",theme.json());prefs.putBoolean("font14.v5",true);}}catch(Exception ignored){}
        rename.setSelected(prefs.getBoolean("rename",true)); grouping.setSelected(prefs.getBoolean("group",true)); motion.setSelected(prefs.getBoolean("motion",true));
        rename.selectedProperty().addListener((o,a,b)->prefs.putBoolean("rename",b)); grouping.selectedProperty().addListener((o,a,b)->prefs.putBoolean("group",b)); motionSpeed=prefs.getDouble("motionSpeed",1);animations.configure(motion.isSelected(),motionSpeed);motion.selectedProperty().addListener((o,a,b)->{prefs.putBoolean("motion",b);animations.configure(b,motionSpeed);if(!b)MorphSurface.closeAll(stage.getScene());decorate(root,theme);if(editor!=null)editor.setMotion(b,motionSpeed);});
        decorate(root,theme);
        tileMode=prefs.getBoolean("file.tileMode",true);tileScale=Math.max(.65,Math.min(1.5,prefs.getDouble("tileScale",1)));colorIcons=prefs.getBoolean("colorIcons",true);VBox side=new VBox(5);sidebar=side;side.getStyleClass().add("sidebar");side.setPrefWidth(218);side.setMinWidth(190);
        Label brand=localizedLabel(WorkspaceBrand.NAME,"brand");brand.setId("brand");
        brand.setWrapText(true);brand.setMaxWidth(Double.MAX_VALUE);
        brand.setGraphic(new javafx.scene.image.ImageView(new javafx.scene.image.Image(getClass().getResource("brand/"+"sovietwave"+"-32.png").toExternalForm(),32,32,true,true)));VBox navBox=new VBox(5);side.getChildren().addAll(brand,navBox);ToggleGroup group=new ToggleGroup();
        String[] names={"Рабочий план","Задания","Календарь","Заметки","Директории","Недавние","GitHub","Загрузки","Настройки"}, icons={"list","book-open","calendar","file-text","folder","history","github","download","settings"};
        for(int i=0;i<names.length;i++){String name=names[i];ToggleButton b=UiLanguage.localized(new ToggleButton("",Icons.icon(icons[i],24)),name);b.setUserData(name);b.getStyleClass().add("nav");b.setToggleGroup(group);b.setMaxWidth(Double.MAX_VALUE);b.setOnAction(e->show(name));nav.put(name,b);if(name.equals("Директории")){b.setOnDragOver(e->{if(RepositoryBrowser.remoteDrag(e)){e.acceptTransferModes(TransferMode.COPY);if(!page.equals(name)){springTimer.setOnFinished(a->show(name));if(springTimer.getStatus()!=Animation.Status.RUNNING)springTimer.playFromStart();}e.consume();}});b.setOnDragExited(e->springTimer.stop());b.setOnDragDropped(e->{if(RepositoryBrowser.remoteDrag(e)&&store!=null){e.setDropCompleted(RepositoryBrowser.dropRemote(e,store.root,current));e.consume();}});}if(name.equals("Задания")){b.setOnDragOver(e->{if(academic!=null&&academic.isNoteDrag(e)){e.acceptTransferModes(TransferMode.COPY_OR_MOVE);if(!page.equals(name)){springTimer.setOnFinished(a->show(name));if(springTimer.getStatus()!=Animation.Status.RUNNING)springTimer.playFromStart();}e.consume();}});b.setOnDragExited(e->springTimer.stop());}navBox.getChildren().add(b);}
        Region spacer=new Region();VBox.setVgrow(spacer,Priority.ALWAYS);account.getStyleClass().add("muted");Label pinTitle=localizedLabel("Закреплённые","muted");side.getChildren().addAll(pinTitle,pinsBox,spacer);MenuButton profile=new MenuButton();profile.textProperty().bind(account.textProperty());profile.setGraphic(Icons.icon("log-in"));profile.setMaxWidth(Double.MAX_VALUE);profile.setPopupSide(Side.TOP);MorphMenuSkin.install(profile,()->theme,animations);profile.setId("profile-actions");profile.setOnShowing(e->profileActions(profile));profileActions(profile);side.getChildren().add(profile);sidebarController=new SidebarController(side,navBox,brand,pinTitle,pinsBox,profile,nav,prefs,animations);root.setLeft(sidebarController.host);installTopControls();
        academic=new AcademicView(animations,()->theme,this::error,id->all.stream().filter(h->h.id().equals(id)).findFirst().ifPresentOrElse(this::detail,()->UiLanguage.display(status,"Задание недоступно в текущей сессии")),p->{if(Files.isDirectory(p)){go(p);show("Директории");}else openPath(p);},this::show,this::styleDialog,this::academicNotices);pages.put("Рабочий план",academic.home());pages.put("Календарь",academic.calendar());pages.put("Заметки",academic.notes());pages.put("Задания",tasksPage());pages.put("Директории",filesPage());pages.put("Недавние",recentPage());repositoryBrowser=new RepositoryBrowser(new GitHubClient(),prefs,()->store==null?null:store.root,()->current,p->{if(store!=null&&p.startsWith(store.root)){status.setText(UiLanguage.text("Скачано из GitHub: ")+p.getFileName());scan();scanSecond();}},getHostServices()::showDocument,this::sizeControl);pages.put("GitHub",repositoryBrowser);pages.put("Загрузки",DownloadCenter.INSTANCE.view(downloadProfile,p->{if(store!=null&&p.startsWith(store.root)){go(Files.isDirectory(p)?p:p.getParent());show("Директории");}else UiLanguage.display(status,"Файл относится к другой рабочей среде");}));StackPane centerLayer=new StackPane(content);root.setCenter(centerLayer);
        noticeUndo=localizedButton("Отменить",null,()->undo(false));noticeUndo.setVisible(false);noticeUndo.managedProperty().bind(noticeUndo.visibleProperty());noticeCancel=localizedButton("Стоп",null,()->{if(cancellation!=null)cancellation.set(true);noticeCancel.setDisable(true);UiLanguage.display(status,"Остановка после текущего элемента…");});noticeCancel.setTooltip(UiLanguage.tooltip("Остановить после текущего файла"));noticeCancel.setVisible(false);noticeCancel.managedProperty().bind(noticeCancel.visibleProperty());footer=new HBox(12,technicalDisplay,activity,noticeUndo,noticeCancel,localizedButton("История",null,this::notificationHistory),localizedButton("×",null,()->{if(!busy)nextTechnical();}));footer.getStyleClass().add("status");footer.setAlignment(Pos.CENTER_LEFT);technicalDisplay.getStyleClass().add("muted");technicalDisplay.setWrapText(true);HBox.setHgrow(technicalDisplay,Priority.ALWAYS);technicalDisplay.setMaxWidth(Double.MAX_VALUE);activity.setPrefWidth(85);activity.setVisible(false);activity.managedProperty().bind(activity.visibleProperty());footer.setMaxWidth(465);footer.setMaxHeight(Region.USE_PREF_SIZE);StackPane.setAlignment(footer,Pos.BOTTOM_RIGHT);StackPane.setMargin(footer,new Insets(0,20,20,20));centerLayer.getChildren().add(footer);footer.setVisible(false);footer.setManaged(false);centerLayer.getChildren().add(topNotices.stack());status.textProperty().addListener((o,a,b)->showNotice(b));statusTimer.setOnFinished(e->{if(!busy)nextTechnical();});
        Scene scene=new Scene(root,Math.max(900,prefs.getDouble("windowW",1180)),Math.max(560,prefs.getDouble("windowH",740)));stage.setScene(scene);popupMotion=new PopupMotion(stage,()->theme,animations);stage.setTitle(WorkspaceBrand.TITLE);WorkspaceBrand.icon(stage,prefs.getBoolean("brand.soviet",false));scene.addEventFilter(KeyEvent.KEY_PRESSED,e->{if(loginPageVisible)return;if(e.getCode()==KeyCode.ESCAPE&&sidebarController.cancel()){e.consume();return;}if(e.isShortcutDown()&&e.isShiftDown()&&e.getCode()==KeyCode.B){toggleSidebar();e.consume();return;}if(e.isShortcutDown()&&(e.getCode()==KeyCode.C||e.getCode()==KeyCode.X)&&scene.getFocusOwner() instanceof TextInputControl input&&!(input instanceof PasswordField)&&!input.getSelectedText().isBlank()){clipboardHistory.addText(input.getSelectedText());}else if(e.isShortcutDown()&&e.getCode()==KeyCode.K){commands();e.consume();}else if(e.isShortcutDown()&&e.isShiftDown()&&e.getCode()==KeyCode.F){globalSearch();e.consume();}else if(e.isShortcutDown()&&e.isShiftDown()&&e.getCode()==KeyCode.N){newWindow(current);e.consume();}else if(e.isAltDown()&&e.getCode()==KeyCode.V){clipboardDialog();e.consume();}else if(e.isShortcutDown()&&e.getCode()==KeyCode.L&&page.equals("Директории")){if(selectedDrive!=null&&driveTabs.containsKey(selectedDrive))driveTabs.get(selectedDrive).focusSearch();else editAddress();e.consume();}});scene.addEventFilter(MouseEvent.MOUSE_PRESSED,e->{if(e.getButton()==MouseButton.PRIMARY&&context!=null&&context.isShowing()){context.hide();clearSelection();secondSelection=List.of();}if(pendingRename!=null&&inlineInput!=null&&commitInline!=null){Node target=e.getPickResult().getIntersectedNode();for(Node n=target;n!=null;n=n.getParent())if(n==inlineInput)return;if(e.getButton()==MouseButton.PRIMARY)commitInline.run();}});stage.focusedProperty().addListener((o,a,b)->{if(!b)finishMarquee();});stage.setMinWidth(900);stage.setMinHeight(560);root.setOnDragOver(e->{if(isInternalDrag(e)&&!stage.isFocused()){stage.toFront();stage.requestFocus();}});stage.setOnCloseRequest(e->{if(foreignComputer&&!busy&&!DownloadCenter.INSTANCE.hasActive()){e.consume();logout();return;}if(busy||DownloadCenter.INSTANCE.hasActive()){e.consume();UiLanguage.display(status,"Дождитесь окончания загрузок или отмените очередь");}else if(editor!=null&&!editor.requestClose())e.consume();});double sx=prefs.getDouble("windowX",Double.NaN),sy=prefs.getDouble("windowY",Double.NaN);if(Double.isFinite(sx)&&Double.isFinite(sy)&&Screen.getScreens().stream().anyMatch(screen->screen.getVisualBounds().contains(sx+50,sy+20))){stage.setX(sx);stage.setY(sy);}backgroundAppearance=new BackgroundAppearance(new BackgroundEngine(Path.of(System.getProperty("user.home")),prefs),this::backgroundTargets,this::error,theme);stage.show();if(windows.size()==1){PerformanceMetrics.startup("window");FxLatencyMonitor.start();}if(windows.size()==1&&PerformancePolicy.mode().prewarm){var warm=new PauseTransition(Duration.seconds(2));warm.setOnFinished(e->{if(!closed&&PerformancePolicy.mode().prewarm)Thread.ofVirtual().start(PreviewEngine::prewarm);});warm.play();}if(windows.size()==1)sound(NotificationSounds.Event.STARTUP);backgroundAppearance.reload();stage.xProperty().addListener((o,a,b)->{if(!stage.isMaximized())prefs.putDouble("windowX",b.doubleValue());});stage.yProperty().addListener((o,a,b)->{if(!stage.isMaximized())prefs.putDouble("windowY",b.doubleValue());});if(prefs.getBoolean("maximized",false))stage.setMaximized(true);stage.widthProperty().addListener((o,a,b)->{if(!stage.isMaximized())prefs.putDouble("windowW",b.doubleValue());});stage.heightProperty().addListener((o,a,b)->{if(!stage.isMaximized())prefs.putDouble("windowH",b.doubleValue());});stage.maximizedProperty().addListener((o,a,b)->prefs.putBoolean("maximized",b));show("Задания");root.requestFocus();
        try{monitor=new DirectoryMonitor((dir,paths)->{directoryIndex.changed(dir,paths);if(watchQueued.compareAndSet(false,true))Platform.runLater(()->{watchQueued.set(false);if(closed)return;watchDebounce.setOnFinished(a->{if(page.equals("Директории")&&!busy&&dragged.isEmpty()&&pendingRename==null){scan(false);scanSecond(false);}});watchDebounce.playFromStart();});});}catch(IOException ignored){}refresh=new Timeline(new KeyFrame(Duration.seconds(PerformancePolicy.mode().pollSeconds),e->{if(page.equals("Директории")&&!busy&&!marqueeDragging&&pendingRename==null&&dragged.isEmpty()){scan();scanSecond();}}));refresh.setCycleCount(Animation.INDEFINITE);refresh.play();if(initialSession==null){if(Boolean.getBoolean("jw.demo"))demo();else restoreProfile();}else{install(initialSession);initialSession=null;if(initialTab!=null){directoryTabs.clear();directoryTabs.add(initialTab);initialTab=null;switchTabInternal(0);}else go(initialPath);show("Директории");}
    }
    @Override public void stop(){if(closed)return;stopUpdateCheck();stopVersionWatcher();saveProfileSettings();closeTaskWindows();windows.remove(this);if(windows.isEmpty()){FxLatencyMonitor.stop();sound(NotificationSounds.Event.SHUTDOWN);Thread.ofVirtual().start(()->{PreviewEngine.close();PoiSpreadsheet.close();});}if(academic!=null)academic.close();if(topNotices!=null)topNotices.close();springTimer.stop();watchDebounce.stop();if(monitor!=null)monitor.close();directoryIndex.clear();filePresentation.close();if(repositoryBrowser!=null)repositoryBrowser.close();saveTabs();if(editor!=null)editor.forceStop();closed=true;if(refresh!=null)refresh.stop();if(backupTimer!=null)backupTimer.stop();if(workSyncTimer!=null)workSyncTimer.stop();if(workSyncThread!=null)workSyncThread.interrupt();if(academyReconnect!=null)academyReconnect.stop();if(academyPollRetry!=null)academyPollRetry.stop();if(academyJobThread!=null)academyJobThread.interrupt();if(!extraWindow&&source!=null){AcademySessionStore.forget(source);source.disableReauthentication();}if(marqueeScroll!=null)marqueeScroll.stop();if(popupMotion!=null)popupMotion.close();if(backgroundAppearance!=null)backgroundAppearance.close();animations.close();}
    private Label localizedLabel(String key,String style){return UiLanguage.localized(label("",style),key);}
    private Button localizedButton(String key,String icon,Runnable action){return UiLanguage.localized(button(UiLanguage.text(key),icon,action),key);}
    private MenuItem localizedMenu(String key,Runnable action){MenuItem m=UiLanguage.localized(menu("",action),key);UiComponents.decorate(m,key);return m;}
    private MenuItem localizedItem(String key,String icon,Runnable action){return UiLanguage.localized(item("",icon,action),key);}
    private Label label(String text,String style){Label l=new Label(text);if(style!=null)l.getStyleClass().add(style);return l;}
    private Button button(String text,String icon,Runnable action){Button b=new Button(text,icon==null?null:Icons.icon(icon));sizeControl(b);if(text.isEmpty()&&icon!=null){String title=icon.equals("chevron-left")?"Назад":"Вперёд";b.setAccessibleText(title);b.setTooltip(new Tooltip(title));}b.setOnAction(e->{try{if("refresh-cw".equals(icon)&&animations.enabled()&&b.getGraphic()!=null){Node g=b.getGraphic();if(g.getProperties().get("refresh.motion") instanceof RotateTransition previous)previous.stop();g.setRotate(0);RotateTransition turn=new RotateTransition(Duration.millis(450),g);turn.setToAngle(360);turn.setInterpolator(Interpolator.EASE_BOTH);turn.setOnFinished(a->g.setRotate(0));g.getProperties().put("refresh.motion",turn);turn.play();}action.run();}catch(Exception ex){error(ex);}});return b;}
    private HBox row(Node... nodes){HBox h=new HBox(8,nodes);h.setAlignment(Pos.CENTER_LEFT);return h;}
    private VBox base(String title,String subtitle){Label heading=localizedLabel(title,"heading");VBox v=new VBox(15,heading,localizedLabel(subtitle,"muted"));v.getStyleClass().add("page");v.setMinSize(0,0);return v;}
    private void show(String name){
        if(loginPageVisible)return;
        long pageStart=System.nanoTime();
        Node node=pages.get(name);
        if(name.equals("Настройки")){
            try{
                if(node==null){
                    node=settingsPage();
                    pages.put(name,node);
                }else refreshAccountSettings();
            }catch(RuntimeException failure){
                // Prepare the page before changing navigation state. Keep the current
                // section usable if an optional Settings control cannot be created.
                ToggleButton previous=nav.get(page);
                if(previous!=null)previous.setSelected(true);
                System.getLogger(FxWorkspace.class.getName()).log(System.Logger.Level.ERROR,"Не удалось открыть настройки",failure);
                error(failure);
                return;
            }
        }
        if(node==null)return;
        if(!Objects.equals(page,name)){
            finishMarquee();
            MorphSurface.closeAll(stage.getScene());
            if(popupMotion!=null)popupMotion.dismiss();
        }
        if(academic!=null)academic.show(name);
        if(!Objects.equals(page,name))sound(NotificationSounds.Event.NAVIGATION);
        page=name;nav.get(name).setSelected(true);
        for(Node previous:content.getChildren())animations.reset(previous);
        if(!content.getChildren().contains(node)){
            content.getChildren().setAll(node);animations.enter(node,160,4,0);
        }
        if(footer!=null)StackPane.setMargin(footer,new Insets(0,20,name.equals("Директории")&&selectionBar.isVisible()?80:20,20));
        if(name.equals("Директории")){scan();scanSecond();}
        else if(name.equals("Недавние"))refreshRecent();
        else if(name.equals("GitHub")&&repositoryBrowser!=null)repositoryBrowser.restoreAccount();
        if(backgroundAppearance!=null)backgroundAppearance.refresh();
        Platform.runLater(()->PackCheckBoxes.install(root));
        PerformanceMetrics.preview(PerformancePolicy.mode(),"section",pageStart);
    }
    private <T> void work(String message,Callable<T> job,Consumer<T> success){work(message,job,success,this::error);}
    private <T> void work(String message,Callable<T> job,Consumer<T> success,Consumer<Throwable> failure){if(busy){UiLanguage.display(status,"Дождитесь завершения операции");return;}busy=true;activity.setProgress(-1);activity.setVisible(true);noticeUndo.setVisible(false);noticeCancel.setVisible(false);long historyBefore=operations.revision();setFooter(true);statusTimer.stop();UiLanguage.display(status,message);Object gate=mutationGate;var journalStore=store;Thread.ofVirtual().name("orbita-work").start(()->{try{T value; synchronized(gate){value=job.call();if(journalStore!=null&&(operations.revision()!=historyBefore||message.startsWith("Отмена")||message.startsWith("Повтор")))ChangeJournal.add(journalStore.root,message,operations.revision()!=historyBefore?operations.undoDescription():message);}Platform.runLater(()->{if(closed)return;busy=false;activity.setVisible(false);noticeCancel.setVisible(false);cancellation=null;UiLanguage.display(status,"Готово");try{success.accept(value);if(!busy&&operations.revision()!=historyBefore&&operations.canUndo()&&!status.getText().startsWith(UiLanguage.text("Ошибка"))&&!message.startsWith("Отмена")&&!message.startsWith("Повтор")){if(status.getText().equals(UiLanguage.text("Готово"))){UiLanguage.display(status,"Операция завершена");sound(NotificationSounds.Event.OPERATION_SUCCESS);}updatePins();noticeUndo.setTooltip(new Tooltip(operations.undoDescription()));noticeUndo.setVisible(true);}}catch(Exception e){failure.accept(e);}});}catch(Exception e){Platform.runLater(()->{if(closed)return;busy=false;activity.setVisible(false);noticeCancel.setVisible(false);cancellation=null;failure.accept(e);});}});}
    private void transferBatch(WorkspaceStore ws,Path dir,List<Path> items,boolean move,Consumer<FileOperations.Result> success){if(busy)return;var flag=new java.util.concurrent.atomic.AtomicBoolean();work(move?"Перемещение файлов…":"Копирование файлов…",()->FileOperations.transfer(ws,dir,items,move,operations,flag::get,done->Platform.runLater(()->{if(busy&&cancellation==flag)activity.setProgress((double)done/Math.max(1,items.size()));})),success);cancellation=flag;noticeCancel.setDisable(false);noticeCancel.setVisible(true);}
    private void styleDialog(Dialog<?> d){d.getDialogPane().getProperties().put(FileBrowserUi.class,new FileBrowserUi.Context(()->theme,animations,()->colorIcons));d.initOwner(stage);WindowChrome.dialog(d,theme);d.addEventHandler(DialogEvent.DIALOG_SHOWN,e->{d.getDialogPane().setOpacity(1);decorate(d.getDialogPane(),theme);Platform.runLater(()->PackCheckBoxes.install(d.getDialogPane()));if(backgroundAppearance!=null)backgroundAppearance.attach(d.getDialogPane().getProperties().get("pw.login")==Boolean.TRUE?BackgroundEngine.Area.LOGIN:BackgroundEngine.Area.DIALOG,d.getDialogPane());});d.addEventHandler(DialogEvent.DIALOG_HIDDEN,e->{animations.reset(d.getDialogPane());if(backgroundAppearance!=null)backgroundAppearance.detach(d.getDialogPane());});d.setResizable(true);DialogPane p=d.getDialogPane();decorate(p,theme);p.getStyleClass().add("root");p.setGraphic(null);p.setMinWidth(440);p.setPrefWidth(520);p.getButtonTypes().addListener((javafx.collections.ListChangeListener<ButtonType>)c->localizeButtons(p));localizeButtons(p);}
    private void localizeButtons(DialogPane p){if(p.lookupButton(ButtonType.OK) instanceof Button b)UiLanguage.display(b,"ОК");if(p.lookupButton(ButtonType.CANCEL) instanceof Button b)UiLanguage.display(b,"Отмена");if(p.lookupButton(ButtonType.CLOSE) instanceof Button b)UiLanguage.display(b,"Закрыть");}
    private void sound(NotificationSounds.Event event){NotificationSounds.fire(event);}
    private void error(Throwable e){sound(NotificationSounds.Event.ERROR);String message=Objects.toString(e.getMessage(),e.getClass().getSimpleName());status.setText(UiLanguage.text("Ошибка: ")+message);Alert a=new Alert(Alert.AlertType.ERROR,message,ButtonType.OK);styleDialog(a);UiLanguage.title(a,"Ошибка");a.setHeaderText(null);a.setGraphic(null);a.show();}
    private boolean confirm(String title,String text){sound(NotificationSounds.Event.CONFIRMATION);Alert a=new Alert(Alert.AlertType.CONFIRMATION,text,ButtonType.OK,ButtonType.CANCEL);styleDialog(a);UiLanguage.title(a,title);a.setContentText(UiLanguage.text(text));a.setHeaderText(null);a.setGraphic(null);return a.showAndWait().orElse(ButtonType.CANCEL)==ButtonType.OK;}
    private Optional<String> ask(String title,String initial){
        Dialog<String> d=new Dialog<>();styleDialog(d);d.setTitle(title);
        TextArea input=new TextArea(initial);input.setId("file-name-input");input.setWrapText(true);input.setPrefRowCount(3);input.setMinHeight(85);
        input.setTextFormatter(new TextFormatter<String>(c->c.getText().contains("\n")||c.getText().contains("\r")?null:c));
        Label caption=localizedLabel("Имя:",null);caption.setLabelFor(input);VBox body=new VBox(8,caption,input);body.setFillWidth(true);d.getDialogPane().setContent(body);
        d.getDialogPane().getButtonTypes().addAll(ButtonType.OK,ButtonType.CANCEL);Node ok=d.getDialogPane().lookupButton(ButtonType.OK);ok.disableProperty().bind(input.textProperty().isEmpty());
        input.addEventFilter(KeyEvent.KEY_PRESSED,e->{if(e.getCode()==KeyCode.ENTER){e.consume();if(!input.getText().isBlank())((Button)ok).fire();}});
        d.setResultConverter(b->b==ButtonType.OK?input.getText():null);d.setOnShown(e->{input.requestFocus();input.selectAll();});
        return d.showAndWait().filter(n->!n.isBlank());
    }
    private record DemoStartup(Session session,Optional<String> warning){}
    private void demo(){work("Подготовка рабочей среды…",()->{WorkspaceStore ws=new WorkspaceStore(WorkspaceBrand.root(prefs,true));LocalDate d=LocalDate.now();List<Homework> h=List.of(sample("demo27","Введение в Python","Урок №27",d.plusDays(3),0,HomeworkStatus.pending),sample("demo26","Введение в Python","Урок №26",d.plusDays(1),1,HomeworkStatus.review),sample("demo11","Информатика РПО","Урок №11",d.plusDays(5),0,HomeworkStatus.pending),sample("demo10","Информатика РПО","Урок №10",d.minusDays(2),0,HomeworkStatus.done));prepare(ws,h);return new DemoStartup(new Session(ws,null,h),DemoExamples.trySeed(ws.root));},result->{install(result.session());result.warning().ifPresent(w->status.setText(UiLanguage.text("Примеры не установлены: ")+w));});}
    private static Homework sample(String id,String subj,String title,LocalDate date,int type,HomeworkStatus s){return new Homework(id,subj,title,"Демонстрационное задание. Создайте программу и проверьте результат.",date,"Преподаватель",s,s==HomeworkStatus.done?5:null,"","","","","","",type,List.of(new Homework.Attachment("demo:"+id+":1","Задание.py"),new Homework.Attachment("demo:"+id+":2","Пример.txt")),s==HomeworkStatus.done||s==HomeworkStatus.review?List.of(new Homework.Attachment("demo:"+id+":mine","Решение.py")):List.of());}
    private static void prepare(WorkspaceStore ws,List<Homework> list)throws IOException{for(Homework h:list)WorkspaceLayout.prepare(ws.root.toFile(),h.subject());}
    private void install(Session s){dismissWelcome();stopUpdateCheck();stopVersionWatcher();boolean newProfile=store==null||!store.root.equals(s.store().root);if(newProfile){recentRevision++;recentFiles.getItems().clear();recentData=Map.of();retryChecked.clear();directoryIndex.clear();filePresentation.clearCache();TileNameCache.clear();PdfPreview.clearCache();PoiSpreadsheet.clearCache();OfficePreview.clearWordCache();}if(newProfile&&!Boolean.getBoolean("jw.demo")&&!extraWindow){try{if(store!=null&&!skipProfileSettingsSave)ProfilePreferences.save(store.root,prefs);String owner=prefs.get("profile.settings.owner","");if(!owner.isBlank()&&!owner.equals(s.store().root.toString())||Files.exists(ProfilePreferences.file(s.store().root)))ProfilePreferences.load(s.store().root,prefs);prefs.put("profile.settings.owner",s.store().root.toString());skipProfileSettingsSave=false;reloadProfileSettings();}catch(Exception e){error(e);}}closeTaskWindows();if(quickDialog!=null&&quickDialog.isShowing())quickDialog.close();if(store!=null&&!store.root.equals(s.store().root)){if(source!=null&&source!=s.source()){AcademySessionStore.forget(source);source.disableReauthentication();}Thread.ofVirtual().start(()->{PreviewEngine.close();PoiSpreadsheet.close();});cloudDrives.clear();DownloadCenter.INSTANCE.discardProfile(store.root);notifications.clear();technicalQueue.clear();}if(academic!=null)academic.flush();pendingRename=null;renameAfterScan=null;store=s.store();try{profileInfo=OrbitaProfile.open(store.root);}catch(Exception ex){profileInfo=null;error(ex);}if(!Boolean.getBoolean("jw.demo")){GitHubSessionStore.selectProfile(store.root,foreignComputer);if(repositoryBrowser!=null)repositoryBrowser.profileChanged();}offlineProfile=s.offline();externalProfile=Files.isRegularFile(store.root.resolve(".journal/external-profile"),LinkOption.NOFOLLOW_LINKS);downloadProfile.set(store.root);if(source!=null&&source!=s.source()){AcademySessionStore.forget(source);source.disableReauthentication();}source=s.source();if(initialSession==null){operations=new OperationHistory();clipboardHistory=new ClipboardHistory();mutationGate=new Object();}directoryTabs.clear();closedTabs.clear();activeTab=0;secondPath=null;if(secondPanel!=null&&splitView!=null)toggleSecond();secondPanel=null;rightActive=false;all.clear();all.addAll(s.tasks());if(topNotices!=null)topNotices.attach(store.root);if(academic!=null)academic.attach(store.root,all,offlineProfile);current=store.root;back.clear();forward.clear();clipboard=List.of();UiLanguage.display(account,profileInfo!=null&&!profileInfo.name().isBlank()?profileInfo.name():offlineProfile?"Академия ТОП (офлайн)":source==null?(externalProfile?"Профиль Орбиты":Boolean.getBoolean("jw.demo")?"Демо-режим":foreignComputer?"Гостевое пространство":"Локальный профиль"):"Академия ТОП");fillSubjects();restoreTabs();refreshTagFilters();updatePins();loadTemplates();clearFiles();scan();refreshCloudLabels();scheduleBackup();scheduleWorkSync();scheduleAcademyReconnect();startVersionWatcher();scheduleUpdateCheck();if(!extraWindow)PerformanceMetrics.startup("profile");if(newProfile&&!extraWindow&&!foreignComputer)Platform.runLater(()->restoreWorkSyncDrive(s.store()));}
    private void reloadProfileSettings(){try{Theme t=Theme.parse(prefs.get("theme",Theme.GRAPHITE.json()));try{UiLanguage.select(UiLanguage.valueOf(prefs.get("ui.language","MODERN")));}catch(IllegalArgumentException ex){UiLanguage.select(UiLanguage.MODERN);}try{Icons.select(Icons.Pack.valueOf(prefs.get("iconPack","LUCIDE")));}catch(IllegalArgumentException ex){Icons.select(Icons.Pack.LUCIDE);}Icons.weight(prefs.get("iconWeight","regular"));motionSpeed=prefs.getDouble("motionSpeed",1);motion.setSelected(prefs.getBoolean("motion",true));animations.configure(motion.isSelected(),motionSpeed);rename.setSelected(prefs.getBoolean("rename",true));grouping.setSelected(prefs.getBoolean("group",true));tileScale=Math.clamp(prefs.getDouble("tileScale",1),.65,1.5);colorIcons=prefs.getBoolean("colorIcons",true);tileMode=prefs.getBoolean("file.tileMode",true);if(sidebarController!=null)sidebarController.reload();if(backgroundAppearance!=null)backgroundAppearance.reload();apply(t);if(backgroundAppearance!=null)backgroundAppearance.themeChanged(t);WorkspaceBrand.icon(stage,prefs.getBoolean("brand.soviet",false));for(Node n:List.of(rename,grouping,motion))if(n.getParent() instanceof Pane parent)parent.getChildren().remove(n);pages.remove("Настройки");cloudLabels.clear();workSyncLabels.clear();if(page.equals("Настройки"))show(page);}catch(Exception e){error(e);}}
    private void saveProfileSettings(){if(store!=null&&!extraWindow&&!Boolean.getBoolean("jw.demo")&&!skipProfileSettingsSave)try{ProfilePreferences.save(store.root,prefs);}catch(Exception e){System.err.println("Orbita: could not save profile preferences: "+e.getClass().getSimpleName());}}
    private void scheduleAcademyReconnect(){
        if(extraWindow||Boolean.getBoolean("jw.demo"))return;
        if(academyReconnect==null){
            academyReconnect=new Timeline(new KeyFrame(Duration.minutes(AcademyPoll.INTERVAL_MINUTES),e->pollAcademy()));
            academyReconnect.setCycleCount(Animation.INDEFINITE);
        }
        if(academyPollRetry!=null)academyPollRetry.stop();
        academyLoginRequired=false;
        academyReconnect.playFromStart();
        if(offlineProfile&&source==null)Platform.runLater(()->reconnectAcademy(false));
    }
    private void pollAcademy(){
        if(closed||store==null||loginPageVisible||academyLoginRequired||(source==null&&!offlineProfile))return;
        if(busy||AcademyPoll.running(store.root)){
            if(academyPollRetry==null){academyPollRetry=new PauseTransition(Duration.seconds(15));academyPollRetry.setOnFinished(e->pollAcademy());}
            academyPollRetry.playFromStart();return;
        }
        if(source!=null)sync(true);else reconnectAcademy(false);
    }
    private <T> void academyJob(WorkspaceStore ws,boolean background,Callable<T> job,Consumer<T> success,Consumer<Throwable> failure){
        if(busy||!AcademyPoll.tryStart(ws.root))return;
        if(!background)UiLanguage.display(status,"Синхронизация Академии…");
        academyJobThread=Thread.ofVirtual().start(()->{
            T result=null;Throwable problem=null;
            try{result=job.call();}catch(Exception ex){problem=ex;}
            T value=result;Throwable error=problem;
            Platform.runLater(()->{
                AcademyPoll.finish(ws.root);academyJobThread=null;
                if(closed||store!=ws)return;
                try{if(error==null)success.accept(value);else failure.accept(error);}catch(Exception ex){failure.accept(ex);}
            });
        });
    }
    private CloudDrive primaryAcademyDrive(){
        if(profileInfo==null||profileInfo.primaryProvider().isBlank())return null;
        return cloudDrives.values().stream().filter(d->d.config.provider().name().equals(profileInfo.primaryProvider())).findFirst().orElse(null);
    }
    private void reconnectAcademy(boolean requested){
        if(store==null||busy||AcademyPoll.running(store.root))return;
        if(source!=null){if(requested)sync();return;}
        if(academyLoginRequired){if(requested)login();return;}
        var ws=store;var drive=primaryAcademyDrive();boolean temporary=foreignComputer;
        boolean local=!temporary&&AcademySessionStore.available(ws.root);
        if(!offlineProfile||!local&&drive==null){if(requested)login();return;}
        academyJob(ws,!requested,()->{
            if(local)try{return AcademySessionStore.restore(ws.root);}catch(TopAcademySource.AuthException expired){AcademySessionStore.clear(ws.root);}
            if(drive!=null){var bound=verifiedPrimary(ws,drive);var folders=drive.workspaceFolders(false);
                return CloudAcademySession.restore(CloudAcademySession.cloud(drive,folders.system()),bound,ws.root,temporary);}
            return null;
        },src->{
            if(src==null){academyLoginRequired=true;fillSubjects();showNotice("Для восстановления Академии войдите повторно в настройках профиля");return;}
            academyLoginRequired=false;activateCloudAcademy(src);
        },ex->{
            if(ex instanceof TopAcademySource.AuthException){academyLoginRequired=true;showNotice("Данные входа в Академию больше не действуют. Войдите повторно в настройках профиля.");}
            else if(requested)showNotice("Не удалось подключиться к Академии. Сохранённые задания доступны.");
        });
    }
    private boolean canChangeProfile(){if(busy||store!=null&&AcademyPoll.running(store.root)||workSyncThread!=null||DownloadCenter.INSTANCE.hasActive()||windows.size()>1||!BACKUPS.isEmpty()||driveTabs.values().stream().anyMatch(CloudExplorer::inProgress)||!submissionWindows.isEmpty()||store!=null&&pendingDrafts.stream().anyMatch(k->k.root().equals(store.root))){showNotice("Завершите операции и закройте дополнительные окна");return false;}if(editor!=null&&!editor.requestClose())return false;if(quickDialog!=null&&quickDialog.isShowing())quickDialog.close();if(backgroundAppearance!=null&&backgroundAppearance.editing()){showNotice("Сначала завершите редактирование оформления");return false;}return true;}
    private Path localRoot(){return WorkspaceBrand.root(prefs,false).resolve("Local");}
    private boolean signedIn(){return source!=null||offlineProfile||externalProfile||foreignComputer;}
    private void profileActions(MenuButton menu){
        var items=menu.getItems();items.clear();items.add(localizedMenu("Мой профиль",this::openProfileSettings));
        if(source==null)items.add(localizedItem("Войти через Академию ТОП","graduation-cap",this::login));
        if(!signedIn()){
            for(var p:CloudOAuth.Provider.values()){
                MenuItem item=localizedMenu("Войти через "+p.identity,()->cloudSignIn(p,false,false));
                item.setGraphic(ServiceMarks.mark(p,false,18));items.add(item);
            }
            items.add(localizedMenu("Выбрать способ входа",()->login(true)));
        }else items.add(localizedMenu(foreignComputer?"Завершить гостевой сеанс":"Выйти из аккаунта",this::logout));
        if(Boolean.getBoolean("jw.demo"))items.add(localizedMenu("Демо-режим",this::demo));
    }
    private void localProfile(){if(!canChangeProfile())return;if(foreignComputer){logout();return;}work("Открытие рабочего пространства…",()->new Session(new WorkspaceStore(localRoot()),null,List.of()),session->{foreignComputer=false;prefs.remove("lastProfileRoot");install(session);show("Директории");});}
    private void restoreProfile(){String saved=prefs.get("lastProfileRoot","");if(saved.isBlank()){if(prefs.getBoolean("welcomeCompleted",false))localProfile();else login(true);return;}try{Path path=Path.of(saved).toAbsolutePath().normalize();if(!Files.isDirectory(path.resolve(".journal"),LinkOption.NOFOLLOW_LINKS))throw new IOException("Профиль недоступен");work("Открытие профиля…",()->{WorkspaceStore ws=new WorkspaceStore(path);List<Homework> tasks;try{tasks=ws.cachedHomework();}catch(IOException ex){tasks=AcademicStore.open(ws.root).cachedHomework();}return new Session(ws,null,tasks,!Files.isRegularFile(ws.root.resolve(".journal/external-profile"),LinkOption.NOFOLLOW_LINKS)||!tasks.isEmpty()||AcademySessionStore.available(ws.root));},this::install,ex->{prefs.remove("lastProfileRoot");login(true);loginFailure("Не удалось открыть сохранённый профиль. Войдите повторно.");});}catch(Exception ex){prefs.remove("lastProfileRoot");login(true);}}
    private void login(){login(false);}
    private boolean loginPageVisible;
    private LoginView activeLoginView;
    private Dialog<ButtonType> academyDialog;
    private OrbitaProfile profileInfo;
    private void dismissWelcome(){if(academyDialog!=null){academyDialog.close();academyDialog=null;}activeLoginView=null;if(!loginPageVisible)return;loginPageVisible=false;root.setLeft(sidebarController.host);setWelcomeControls(false);}
    private void login(boolean welcome){login(welcome,false);}
    private void login(boolean welcome,boolean renew){
        if(busy)return;if(source!=null&&!renew){showNotice("Учебный журнал уже подключён");return;}if(!canChangeProfile())return;
        boolean full=welcome||store==null;
        CloudDrive primaryDrive=!full&&!foreignComputer&&profileInfo!=null
            ?cloudDrives.values().stream().filter(d->d.config.provider().name().equals(profileInfo.primaryProvider())).findFirst().orElse(null):null;
        LoginView view=new LoginView(full,foreignComputer,store!=null&&(externalProfile||offlineProfile||foreignComputer||renew),
            c->{if(activeLoginView!=null)activeLoginView.pending("Вход в электронный журнал…",false);loginAcademy(c.username(),c.password(),c.shared(),c.remember(),c.automatic()?primaryDrive:null);},
            c->cloudSignIn(c.provider(),c.shared(),false,c.restore()),temporary->{
                if(temporary){if(activeLoginView!=null)activeLoginView.pending("Открытие временного пространства…",false);work("Открытие рабочего пространства…",()->{Path folder=WorkspaceBrand.root(prefs,false).resolve("Temporary");Files.createDirectories(folder);return new Session(new WorkspaceStore(Files.createTempDirectory(folder,"session-")),null,List.of());},session->{foreignComputer=true;prefs.remove("lastProfileRoot");install(session);show("Директории");},ex->loginFailure("Не удалось создать временное пространство."));}
                else{if(activeLoginView!=null)activeLoginView.pending("Открытие локального пространства…",false);work("Открытие рабочего пространства…",()->new Session(new WorkspaceStore(localRoot()),null,List.of()),session->{foreignComputer=false;prefs.putBoolean("welcomeCompleted",true);prefs.remove("lastProfileRoot");install(session);show("Директории");},ex->loginFailure("Не удалось открыть локальное пространство."));}
            },()->{if(cancellation!=null)cancellation.set(true);});
        if(primaryDrive!=null)view.offerAutomaticLogin(primaryDrive.config.provider().disk);
        activeLoginView=view;
        StackPane center=new StackPane(view);center.setPadding(new Insets(18));StackPane.setAlignment(view,Pos.CENTER);
        ScrollPane scroll=new ScrollPane(center);scroll.setFitToWidth(true);scroll.setFitToHeight(true);scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        if(full){MorphSurface.closeAll(stage.getScene());loginPageVisible=true;root.setLeft(null);setWelcomeControls(true);content.getChildren().setAll(scroll);}
        else{Dialog<ButtonType> d=new Dialog<>();academyDialog=d;styleDialog(d);d.setTitle("Подключение Академии ТОП");d.getDialogPane().setContent(scroll);d.getDialogPane().setPrefWidth(530);d.getDialogPane().getButtonTypes().add(ButtonType.CANCEL);d.setOnCloseRequest(e->{if(busy)e.consume();});d.setOnHidden(e->{if(academyDialog==d){academyDialog=null;activeLoginView=null;}});d.show();}
    }
    private void setWelcomeControls(boolean welcome){
        Node toggle=root.lookup("#sidebar-toggle");if(toggle!=null){toggle.setVisible(!welcome);toggle.setManaged(!welcome);}
        if(topNotices!=null){Button bell=topNotices.button();bell.setVisible(!welcome);bell.setManaged(!welcome);}
    }
    private void loginFailure(String message){if(activeLoginView!=null)activeLoginView.fail(message);else showNotice(message);}
    private void loginAcademy(String name,String secret,boolean shared,boolean remember,CloudDrive automaticDrive){
        var enrollment=new java.util.concurrent.atomic.AtomicReference<Boolean>();
        WorkspaceStore existing=(externalProfile||offlineProfile||foreignComputer||source!=null)&&(!shared||foreignComputer)?store:null;boolean persist=remember&&!shared;
        work("Авторизация…",()->{TopAcademySource src=TopAcademySource.login(name,secret);Path profileRoot=existing!=null?existing.root:WorkspaceBrand.root(prefs,false).resolve(Disk.key(name).substring(0,12));
            if(shared&&existing==null){Path temp=WorkspaceBrand.root(prefs,false).resolve("Temporary");Files.createDirectories(temp);profileRoot=Files.createTempDirectory(temp,"session-");}
            WorkspaceStore ws=new WorkspaceStore(profileRoot);Path binding=ws.root.resolve(".journal/academy-account");String identity=Disk.key(name.strip());
            if(Files.exists(binding,LinkOption.NOFOLLOW_LINKS)&&!Files.readString(binding).equals(identity))throw new IOException("К профилю уже подключён другой журнал. Сначала отвяжите его.");
            if(!Files.exists(binding,LinkOption.NOFOLLOW_LINKS))Files.writeString(binding,identity,StandardOpenOption.CREATE_NEW);
            try{AcademySessionStore.attach(ws.root,src,name,secret,persist,shared);}catch(Exception ex){Platform.runLater(()->showNotice("Сессия Академии не сохранена: защищённое хранилище недоступно"));}
            if(!shared&&existing!=null&&automaticDrive!=null){
                try{
                    var profile=verifiedPrimary(ws,automaticDrive);
                    var folders=automaticDrive.workspaceFolders(false);
                    CloudAcademySession.save(CloudAcademySession.cloud(automaticDrive,folders.system()),profile,ws.root,src.sessionToken(),name,secret);
                    enrollment.set(true);
                }catch(Exception ignored){enrollment.set(false);}
            }
            if(!persist)AcademySessionStore.clear(ws.root);List<Homework> h;try{h=ws.cachedHomework();}catch(IOException ex){h=AcademicStore.open(ws.root).cachedHomework();}return new Session(ws,src,h);
        },session->{foreignComputer=shared;prefs.putBoolean("welcomeCompleted",true);if(shared)prefs.remove("lastProfileRoot");else prefs.put("lastProfileRoot",session.store().root.toString());install(session);show("Задания");
            if(enrollment.get()!=null)showNotice(enrollment.get()?"Автовход в Академию через облачный профиль включён":"Вы вошли в Академию. Сохранить облачную сессию не удалось.");
            sound(NotificationSounds.Event.AUTH_SUCCESS);Platform.runLater(this::sync);},ex->loginFailure(ex instanceof TopAcademySource.AuthException?"Не удалось войти. Проверьте логин и пароль журнала.":"Не удалось подключиться к журналу или открыть профиль. Проверьте сеть и повторите попытку."));
    }
    private void logout(){if(store==null||!canChangeProfile())return;saveProfileSettings();var ws=store;if(academic!=null)academic.flush();if(source==null&&!offlineProfile&&!foreignComputer&&!externalProfile){showNotice("Вы уже в локальном профиле");return;}Path base=WorkspaceBrand.root(prefs,false).toAbsolutePath().normalize();boolean owned=ws.root.getParent()!=null&&(ws.root.getParent().equals(base)&&ws.root.getFileName().toString().matches("[0-9a-f]{12}|[0-9a-f]{32}")||ws.root.getParent().equals(base.resolve("Temporary"))&&ws.root.getFileName().toString().startsWith("session-"));if(!foreignComputer&&!prefs.getBoolean("logout.offer."+Disk.key(ws.root.toString()).substring(0,12),true)){leaveProfile();return;}if(!owned){if(confirm("Выйти","Локальные файлы останутся доступны через Проводник. Этот каталог не управляется автоматической очисткой."))leaveProfile();return;}work("Подсчёт файлов…",()->ProfileCleanup.inspect(ws.root),plan->showLogout(plan,ws));}
    private void leaveProfile(){leaveProfile(false);}
    private void leaveProfile(boolean removeGuest){
        Path previous=store.root,base=WorkspaceBrand.root(prefs,false).toAbsolutePath().normalize();
        boolean clean=removeGuest&&foreignComputer;
        work("Выход из профиля…",()->{var next=new Session(new WorkspaceStore(localRoot()),null,List.of());GitHubSessionStore.clear();AcademySessionStore.clear(store.root);if(foreignComputer||profileInfo==null||!prefs.getBoolean("academy.trusted."+profileInfo.id(),false))CloudAcademyCredentials.clearDeviceKey(store.root);for(var p:CloudOAuth.Provider.values())CloudProfiles.clear(store.root,p);return next;},session->{prefs.remove("lastProfileRoot");prefs.putBoolean("welcomeCompleted",false);foreignComputer=false;install(session);login(true);
            if(clean)work("Удаление временного профиля…",()->{
                ProfileCleanup.removeGuest(base,previous);return true;
            },ignored->{},ex->loginFailure("Не все файлы временного профиля удалось удалить. Закройте открытые файлы и проверьте папку Temporary."));
        });}
    private void showLogout(ProfileCleanup.Plan plan,WorkspaceStore ws){if(store!=ws)return;Dialog<ButtonType> d=new Dialog<>();styleDialog(d);d.setTitle("Выход из аккаунта");Label warning=label("Ваши файлы могут остаться доступны другим пользователям этого ПК. Удаление необратимо и не затрагивает работы, уже отправленные в Академию, или облачные оригиналы.","muted");warning.setWrapText(true);Map<ProfileCleanup.Category,CheckBox> boxes=new EnumMap<>(ProfileCleanup.Category.class);VBox form=new VBox(12,warning);Label total=new Label();Runnable sum=()->{Set<ProfileCleanup.Category> chosen=EnumSet.noneOf(ProfileCleanup.Category.class);boxes.forEach((c,b)->{if(b.isSelected())chosen.add(c);});total.setText("Освободится: "+DownloadCenter.format(plan.bytes(chosen))+"    файлов: "+plan.count(chosen));};for(var category:ProfileCleanup.Category.values()){CheckBox box=new CheckBox(category.folder+"    "+DownloadCenter.format(plan.bytes(Set.of(category))));box.setSelected(foreignComputer);box.selectedProperty().addListener((o,a,b)->sum.run());boxes.put(category,box);form.getChildren().add(box);}sum.run();form.getChildren().addAll(row(localizedButton("Выбрать всё",null,()->boxes.values().forEach(b->b.setSelected(true))),localizedButton("Снять выделение",null,()->boxes.values().forEach(b->b.setSelected(false)))),total);
        CheckBox backup=new CheckBox("Экспортировать резервную копию перед удалением");ComboBox<String> cloud=new ComboBox<>();cloud.getItems().add("Без облачной копии");for(var provider:cloudDrives.keySet())cloud.getItems().add(provider.disk);cloud.setValue("Без облачной копии");form.getChildren().addAll(backup,label("Выгрузить резервную копию перед выходом",null),cloud);d.getDialogPane().setContent(form);ButtonType exit=new ButtonType("Выйти",ButtonBar.ButtonData.OK_DONE);d.getDialogPane().getButtonTypes().addAll(exit,ButtonType.CANCEL);if(d.showAndWait().orElse(ButtonType.CANCEL)!=exit)return;Set<ProfileCleanup.Category> selected=EnumSet.noneOf(ProfileCleanup.Category.class);boxes.forEach((c,b)->{if(b.isSelected())selected.add(c);});Path export=null;if(backup.isSelected()){FileChooser chooser=new FileChooser();chooser.setTitle("Сохранить резервную копию");chooser.setInitialFileName("Orbita backup.zip");File f=pickFile(chooser,true);if(f==null)return;export=f.toPath();}CloudDrive drive=cloudDrives.values().stream().filter(x->x.config.provider().disk.equals(cloud.getValue())).findFirst().orElse(null);if(selected.isEmpty()&&export==null&&drive==null){leaveProfile();return;}Path dest=export;
        boolean clearGuest=foreignComputer&&selected.size()==ProfileCleanup.Category.values().length;
        if(clearGuest&&dest!=null&&dest.toAbsolutePath().normalize().startsWith(ws.root)){
            showNotice("Сохраните копию за пределами временного профиля.");return;
        }
        if(!selected.isEmpty()&&!confirm("Удалить выбранные файлы?",clearGuest?"Временный профиль вместе со всеми файлами и данными входа будет удалён с этого компьютера.":plan.count(selected)+" файлов будут удалены без перемещения в корзину."))return;
        closeTaskWindows();if(academic!=null)academic.detach();if(topNotices!=null)topNotices.close();AcademicStore.forget(ws.root);AcademicNotices.forget(ws.root);saveTabs();root.setDisable(true);work("Очистка профиля…",()->{Path temporary=null;try{WorkspaceArchive archive=archiveEngine();Path zip=dest;if(zip==null&&drive!=null){temporary=Files.createTempDirectory("orbita-exit-");zip=temporary.resolve("backup.zip");}if(zip!=null){archive.create(zip,ws.root,true);if(!archive.verify(zip))throw new IOException("Резервная копия не подтверждена");if(drive!=null)drive.backup(zip);}return ProfileCleanup.execute(plan,selected);}finally{if(temporary!=null)PreviewProcess.removeTree(temporary);}},count->{root.setDisable(false);skipProfileSettingsSave=selected.contains(ProfileCleanup.Category.SETTINGS);showNotice("Удалено файлов: "+count);leaveProfile(clearGuest);},ex->{root.setDisable(false);try{var recovered=new WorkspaceStore(ws.root);install(new Session(recovered,source,recovered.cachedHomework(),offlineProfile));}catch(Exception recovery){ex.addSuppressed(recovery);}error(ex);});}
    private void offline(){if(busy)return;DirectoryChooser chooser=new DirectoryChooser();UiLanguage.title(chooser,"Выберите ранее использованный профиль Орбиты");File f=pickDirectory(chooser);if(f==null)return;work("Открытие локального профиля…",()->{Path p=f.toPath();if(!Files.isRegularFile(p.resolve(".journal/academic.json"),LinkOption.NOFOLLOW_LINKS))throw new IOException("В каталоге нет сохранённых данных планировщика");WorkspaceStore ws=new WorkspaceStore(p);return new Session(ws,null,ws.cachedHomework(),true);},this::install);}
    private void sync(){sync(false);}
    private void sync(boolean background){
        if(store==null||busy||AcademyPoll.running(store.root))return;
        if(source==null){if(offlineProfile)reconnectAcademy(!background);else if(!background)status.setText("Подключите Академию ТОП для синхронизации");return;}
        var src=source;var ws=store;String beforeToken=src.sessionToken();CloudDrive sessionDrive=primaryAcademyDrive();
        Object gate=mutationGate;
        List<Homework> previous=List.copyOf(all);
        academyJob(ws,background,()->{
            src.refresh();var snapshot=src.homeworkSnapshot();
            if(sessionDrive!=null&&!beforeToken.equals(src.sessionToken()))try{
                var bound=verifiedPrimary(ws,sessionDrive);var folders=sessionDrive.workspaceFolders(false);
                CloudAcademySession.refresh(CloudAcademySession.cloud(sessionDrive,folders.system()),bound,ws.root,src.sessionToken());
            }catch(Exception ignored){/* renewal does not invalidate working local session */}
            var h=snapshot.merge(previous);
            synchronized(gate){prepare(ws,h);ws.saveHomework(h);}
            for(Homework task:snapshot.items())if(task.status()==HomeworkStatus.review||task.status()==HomeworkStatus.done)SubmissionHistory.observe(ws.root,task.id());
            return snapshot;
        },snapshot->{
            if(source!=src)return;
            if(snapshot.complete())snapshot.items().forEach(task->retryChecked.add(task.id()));
            var h=snapshot.merge(previous);List<Homework> before=List.copyOf(all);
            Set<String> ids=new HashSet<>(all.stream().map(Homework::id).toList());long added=h.stream().filter(x->!ids.contains(x.id())).count();
            all.clear();all.addAll(h);if(academic!=null)academic.sync(all);fillSubjects();
            if(!background&&added==0)sound(NotificationSounds.Event.SYNC_COMPLETE);
            if(topNotices!=null)topNotices.synced(before,h,snapshot.complete());
            if(!background){if(!snapshot.complete())showNotice("Список заданий загружен частично; прежние дедлайны сохранены");else UiLanguage.display(status,"Задания обновлены");}
        },ex->{
            if(source!=src)return;
            if(ex instanceof TopAcademySource.AuthException){
                boolean hadCredentials=AcademySessionStore.active(src)!=null;
                AcademySessionStore.forget(src);src.disableReauthentication();source=null;offlineProfile=true;
                try{AcademySessionStore.clear(ws.root);}catch(IOException ignored){}
                fillSubjects();
                // A failed password renewal must not be repeated every five minutes.
                if(hadCredentials){academyLoginRequired=true;showNotice("Данные входа в Академию больше не действуют. Войдите повторно в настройках профиля.");}
                else if(sessionDrive!=null)reconnectAcademy(false);
                else{academyLoginRequired=true;showNotice("Сессия Академии истекла. Войдите повторно в настройках профиля");}
            }else if(!background)showNotice("Не удалось обновить задания. Сохранённые данные доступны.");
        });
    }
    private static final java.time.format.DateTimeFormatter TASK_DATE=java.time.format.DateTimeFormatter.ofPattern("dd.MM.uuuu");
    private static String taskDate(LocalDate due,String missing){return due==null?missing:TASK_DATE.format(due);}
    private TableColumn<Homework,LocalDate> dueColumn(){
        var c=UiLanguage.localized(new TableColumn<Homework,LocalDate>(),"Срок");c.setPrefWidth(105);
        c.setCellValueFactory(v->new javafx.beans.property.ReadOnlyObjectWrapper<>(v.getValue().due()));
        c.setComparator(Comparator.nullsLast(Comparator.naturalOrder()));
        c.setCellFactory(column->new TableCell<Homework,LocalDate>(){
            @Override protected void updateItem(LocalDate value,boolean empty){super.updateItem(value,empty);setText(empty?null:taskDate(value,"—"));}
        });return c;
    }
    private TableColumn<Homework,Integer> gradeColumn(){var c=UiLanguage.localized(new TableColumn<Homework,Integer>(),"Оценка");c.setPrefWidth(75);c.setCellValueFactory(v->new javafx.beans.property.ReadOnlyObjectWrapper<>(v.getValue().grade()));c.setComparator(Comparator.nullsLast(Comparator.naturalOrder()));c.setCellFactory(column->new TableCell<Homework,Integer>(){
        {getStyleClass().add("grade-cell");}
        @Override protected void updateItem(Integer value,boolean empty){super.updateItem(value,empty);setText(empty?null:Objects.toString(value,"—"));setStyle(empty?"":"-fx-text-fill:"+GradeColors.color(value,theme,theme.surface())+";");}
    });return c;}
    private TableColumn<Homework,String> col(String title,double width,java.util.function.Function<Homework,String> f){var c=UiLanguage.localized(new TableColumn<Homework,String>(),title);c.setPrefWidth(width);c.setCellValueFactory(v->new ReadOnlyStringWrapper(f.apply(v.getValue())));if(title.equals("Предмет"))c.setCellFactory(column->new TableCell<Homework,String>(){
        @Override protected void updateItem(String value,boolean empty){super.updateItem(value,empty);setText(empty?null:value);setStyle(empty||value==null||SubjectColors.mode(prefs)==SubjectColors.Mode.NEUTRAL?"":"-fx-text-fill:"+SubjectColors.readable(SubjectColors.raw(prefs,value),theme.surface(),theme.text())+";");}
    });return c;}
    private void refreshTaskLocale(){tasks.refresh();}
    private ContextMenu taskMenu(Homework h){
        ContextMenu m=new AnimatedContextMenu(localizedMenu("Открыть",()->detail(h)));
        if(SubmissionAccess.canPlan(h))m.getItems().add(localizedMenu("Запланировать выполнение",()->academic.planHomework(h.id())));
        var sendAccess=SubmissionAccess.assess(h,source!=null,busy);
        var sendItem=localizedMenu("Отправить работу",()->submitHomework(h));
        m.getItems().add(sendItem);
        if(!sendAccess.enabled()){sendItem.setDisable(true);var reason=new MenuItem(sendAccess.explanation());reason.setDisable(true);m.getItems().add(reason);}
        List<Homework> selected=List.copyOf(tasks.getSelectionModel().getSelectedItems());if(selected.isEmpty())selected=List.of(h);final List<Homework> picked=selected;
        Menu downloads=new Menu("Скачать выбранное",Icons.icon("download"));
        var materials=localizedMenu("Материалы преподавателей",()->download(picked,false));materials.setDisable(picked.stream().allMatch(x->x.teacherFiles().isEmpty()));
        var mine=localizedMenu("Мои работы",()->download(picked,true));mine.setDisable(picked.stream().allMatch(x->x.studentFiles().isEmpty()));downloads.getItems().addAll(materials,mine);m.getItems().add(downloads);
        m.setStyle(theme.css());m.getScene().getRoot().setStyle(theme.css());m.getScene().getStylesheets().setAll(root.getStylesheets());return m;
    }
    private Node taskTile(Homework h){
        Label name=label(h.title(),null);name.setStyle("-fx-font-weight:bold;");name.setWrapText(true);name.setMinHeight(42);name.setMaxHeight(42);
        Label subject=label(h.subject(),"muted");subject.setMaxWidth(180);subject.setTextOverrun(OverrunStyle.ELLIPSIS);
        Label status=label(UiLanguage.text(h.status().label()),null);Label date=label(taskDate(h.due(),""),"muted");
        Region space=new Region();HBox.setHgrow(space,Priority.ALWAYS);Label grade=label(Objects.toString(h.grade(),""),"section-title");grade.setStyle("-fx-text-fill:"+GradeColors.color(h.grade(),theme,theme.surface())+";");HBox.setMargin(grade,new Insets(0,8,0,0));
        Node subjectIcon=Icons.icon("book-open",18);SubjectColors.accent(prefs,theme,h.subject(),subject,subjectIcon);
        VBox b=new VBox(5,row(subjectIcon,subject),name,row(Icons.icon("calendar",15),date),row(status,space,grade),row(Icons.icon("paperclip",14),label(h.teacherFiles().size()+"", "muted"),Icons.icon("file-text",14),label(h.studentFiles().size()+"", "muted")));b.setMouseTransparent(true);return b;
    }
    private Node tasksPage(){VBox v=base("Задания","Домашние и лабораторные работы");subject.getItems().add("Все предметы");subject.setValue("Все предметы");state.getItems().addAll("Все статусы","Активно","Просрочено","На проверке","Проверено","Удалено","На доработке");state.setValue("Все статусы");kind.getItems().addAll("Все типы","Домашняя","Лабораторная");kind.setValue("Все типы");UiLanguage.prompt(search,"Поиск заданий");UiLanguage.choices(subject,key->key);UiLanguage.choices(state,key->key);UiLanguage.choices(kind,key->key);sizeControl(subject);sizeControl(state);sizeControl(kind);sizeControl(search);for(var combo:List.of(subject,state,kind))MorphComboSkin.install(combo,()->theme,animations);HBox.setHgrow(search,Priority.ALWAYS);FlowPane taskFilters=new FlowPane(8,8,subject,state,kind,search);taskFilters.setId("task-filters");taskFilters.setAlignment(Pos.CENTER_LEFT);search.setPrefWidth(180);search.setMinWidth(80);v.getChildren().add(taskFilters);UiLanguage.languageProperty().addListener(new javafx.beans.value.WeakChangeListener<>(taskLocaleListener));tasks.getStyleClass().addAll("zebra-table","academic-task-table");tasks.getColumns().setAll(List.of(col("Предмет",210,Homework::subject),col("Задание",180,Homework::title),col("Тип",115,h->UiLanguage.text(WorkspaceRules.type(h.type()))),dueColumn(),col("Статус",110,h->UiLanguage.text(h.status().label())),gradeColumn(),col("Файлы",65,h->h.teacherFiles().size()+" / "+h.studentFiles().size())));tasks.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);tasks.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);tasks.setPlaceholder(localizedLabel("Нет заданий по выбранным условиям","muted"));tasks.setRowFactory(t->{TableRow<Homework> r=new TableRow<>();r.setOnMouseClicked(e->{if(e.getClickCount()==2&&!r.isEmpty())detail(r.getItem());});r.setOnContextMenuRequested(e->{if(!r.isEmpty()&&academic!=null){if(!r.isSelected())tasks.getSelectionModel().clearAndSelect(r.getIndex());ContextMenu m=taskMenu(r.getItem());m.show(r,e.getScreenX(),e.getScreenY());e.consume();}});r.setOnDragOver(e->{if(!r.isEmpty()&&academic.isNoteDrag(e)){e.acceptTransferModes(TransferMode.COPY_OR_MOVE);e.consume();}});r.setOnDragDropped(e->{if(!r.isEmpty()&&academic.isNoteDrag(e)){e.setDropCompleted(academic.linkNotesToHomework(e,r.getItem()));e.consume();}});return r;});ItemTiles<Homework> taskTiles=new ItemTiles<>(tasks.getItems(),tasks.getSelectionModel(),230,164,this::taskTile,this::taskMenu,this::detail,(tile,h)->{tile.setStyle(SubjectColors.tile(prefs,theme,h.subject()));tile.setOnDragOver(e->{if(academic!=null&&academic.isNoteDrag(e)){e.acceptTransferModes(TransferMode.COPY_OR_MOVE);e.consume();}});tile.setOnDragDropped(e->{if(academic!=null&&academic.isNoteDrag(e)){e.setDropCompleted(academic.linkNotesToHomework(e,h));e.consume();}});});taskTiles.setId("task-tiles");taskTiles.emptyText(UiLanguage.text("Нет заданий по выбранным условиям"));StackPane taskViews=new StackPane(tasks,taskTiles);RangeSelection.table(taskViews,tasks);VBox.setVgrow(taskViews,Priority.ALWAYS);taskViews.setMinHeight(0);ViewModeSwitch layout=new ViewModeSwitch(prefs.getBoolean("tasks.tiles",false),animations::enabled,tile->{prefs.putBoolean("tasks.tiles",tile);tasks.setVisible(!tile);tasks.setManaged(!tile);taskTiles.active(tile);});layout.setId("task-view-mode");taskFilters.getChildren().add(layout);if(prefs.getBoolean("tasks.tiles",false)){tasks.setVisible(false);tasks.setManaged(false);taskTiles.active(true);}v.getChildren().add(taskViews);Button dl=localizedButton("Материалы","download",()->downloadSelected(false));dl.getStyleClass().add("primary");Button mine=localizedButton("Мои работы","download",()->downloadSelected(true));Runnable downloadState=()->{List<Homework> picked=tasks.getSelectionModel().getSelectedItems().isEmpty()?tasks.getItems():tasks.getSelectionModel().getSelectedItems();dl.setDisable(picked.stream().noneMatch(h->!h.teacherFiles().isEmpty()));mine.setDisable(picked.stream().noneMatch(h->!h.studentFiles().isEmpty()));dl.setTooltip(UiLanguage.tooltip(dl.isDisabled()?"Нет материалов преподавателя":"Скачать материалы преподавателя"));mine.setTooltip(UiLanguage.tooltip(mine.isDisabled()?"Нет отправленных файлов":"Скачать мои работы"));};tasks.getItems().addListener((javafx.collections.ListChangeListener<Homework>)c->downloadState.run());tasks.getSelectionModel().getSelectedItems().addListener((javafx.collections.ListChangeListener<Homework>)c->downloadState.run());downloadState.run();v.getChildren().add(new FlowPane(8,8,dl,mine,localizedButton("Выделить все",null,()->tasks.getSelectionModel().selectAll()),localizedButton("Обновить","refresh-cw",this::sync)));subject.valueProperty().addListener((o,a,b)->filter());state.valueProperty().addListener((o,a,b)->filter());kind.valueProperty().addListener((o,a,b)->filter());search.textProperty().addListener((o,a,b)->filter());return v;}
    private void fillSubjects(){refreshAccountSettings();refreshTaskActions();if(source==null&&!offlineProfile&&!Boolean.getBoolean("jw.demo")){VBox hint=new VBox(10,localizedLabel("Для учебных функций подключите электронный журнал Академии ТОП","muted"),localizedButton("Подключить учебный журнал", "log-in",this::login));hint.setAlignment(Pos.CENTER);tasks.setPlaceholder(hint);}else tasks.setPlaceholder(localizedLabel("Нет заданий по выбранным условиям","muted"));String old=subject.getValue();subject.getItems().setAll("Все предметы");all.stream().map(Homework::subject).distinct().sorted().forEach(subject.getItems()::add);subject.setValue(subject.getItems().contains(old)?old:"Все предметы");filter();}
    private void refreshTaskActions(){
        for(var entry:taskWindows.entrySet()){
            Homework task=all.stream().filter(h->h.id().equals(entry.getKey())).findFirst().orElse(null);
            var access=SubmissionAccess.assess(task,source!=null,false);
            var pane=entry.getValue().getDialogPane();Node button=pane.lookup("#task-submit");Node reason=pane.lookup("#task-submit-reason");
            if(button!=null)button.setDisable(!access.enabled());if(reason instanceof Label label)label.setText(access.explanation());
        }
    }
    private void filter(){if(subject.getValue()==null||state.getValue()==null||kind.getValue()==null)return;List<Homework> selected=List.copyOf(tasks.getSelectionModel().getSelectedItems());tasks.getItems().setAll(all.stream().filter(h->WorkspaceRules.matches(h.subject(),h.status().label(),h.title(),subject.getValue(),state.getValue(),search.getText())).filter(h->kind.getValue().equals("Все типы")||WorkspaceRules.type(h.type()).equals(kind.getValue())).sorted(Comparator.comparing(Homework::due,Comparator.nullsLast(Comparator.naturalOrder()))).toList());Set<String> selectedIds=new HashSet<>(selected.stream().map(Homework::id).toList());tasks.getSelectionModel().clearSelection();for(int i=0;i<tasks.getItems().size();i++)if(selectedIds.contains(tasks.getItems().get(i).id()))tasks.getSelectionModel().select(i);}
    private final Map<String,Dialog<ButtonType>> taskWindows=new HashMap<>();

    private final Map<String,Dialog<ButtonType>> submissionWindows=new HashMap<>();
    private final Set<String> retryChecked=new HashSet<>();
    private record SubmissionOutcome(ru.javajournal.core.service.WorkSubmission.Result result, List<Homework> tasks, boolean durable) {}
    private void closeTaskWindows(){closeCloudTabs();for(var d:List.copyOf(submissionWindows.values()))d.close();submissionWindows.clear();for(var d:List.copyOf(taskWindows.values()))d.close();taskWindows.clear();}
    private void detail(Homework h){if(h==null)return;var existing=taskWindows.get(h.id());if(existing!=null){if(existing.getDialogPane().getScene().getWindow() instanceof Stage window){window.setIconified(false);window.toFront();window.requestFocus();}return;}var profile=store;Dialog<ButtonType> d=new Dialog<>();d.initModality(Modality.NONE);styleDialog(d);d.setTitle(h.title());d.setResizable(true);VBox body=new VBox(14);Label heading=label(h.title(),"section-title");heading.setWrapText(true);body.getChildren().addAll(label(h.subject(),"muted"),heading,label(WorkspaceRules.type(h.type()),"muted"));GridPane meta=new GridPane();meta.setHgap(20);meta.setVgap(5);String[][] values={{"Срок сдачи",taskDate(h.due(),"—")},{"Статус",h.status().label()},{"Преподаватель",Objects.toString(h.teacher(),"—")},{"Оценка",Objects.toString(h.grade(),"—")}};for(int i=0;i<values.length;i++){Label value=label(values[i][1],null);value.setWrapText(true);if(i==3)value.setStyle("-fx-text-fill:"+GradeColors.color(h.grade(),theme,theme.background())+";-fx-font-weight:bold;");meta.add(label(values[i][0],"muted"),i%2,(i/2)*2);meta.add(value,i%2,(i/2)*2+1);}ColumnConstraints cc=new ColumnConstraints();cc.setPercentWidth(50);meta.getColumnConstraints().addAll(cc,new ColumnConstraints());meta.getColumnConstraints().get(1).setPercentWidth(50);body.getChildren().add(meta);if(h.description()!=null&&!h.description().isBlank()){body.getChildren().add(localizedLabel("Задание","section-title"));TextArea description=new TextArea(Objects.toString(h.description(),""));description.setEditable(false);description.setWrapText(true);description.setPrefRowCount(h.description()==null||h.description().isBlank()?1:4);description.getStyleClass().add("read-only-document");SelectableText.install(description);body.getChildren().add(description);}if(h.teacherComment()!=null&&!h.teacherComment().isBlank()){TextArea comment=new TextArea(h.teacherComment());comment.setEditable(false);comment.setWrapText(true);comment.setPrefRowCount(3);comment.getStyleClass().add("read-only-document");SelectableText.install(comment);body.getChildren().addAll(localizedLabel("Комментарий преподавателя","section-title"),comment);}VBox attachments=new VBox(14,localizedLabel("Материалы преподавателя","section-title"),attachmentRows(h,false),localizedLabel("Мои работы","section-title"),attachmentRows(h,true));
        ResponsiveTaskDetail document=new ResponsiveTaskDetail(body,attachments);ScrollPane sc=new ScrollPane(document);sc.setFitToWidth(true);sc.setPrefViewportHeight(440);sc.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);d.getDialogPane().setPrefWidth(690);d.getDialogPane().setContent(sc);ButtonType folder=new ButtonType(UiLanguage.text("Рабочая папка")),plan=new ButtonType(UiLanguage.text("Запланировать"));ButtonType send=new ButtonType(UiLanguage.text("Отправить работу"));d.getDialogPane().getButtonTypes().addAll(send,folder,ButtonType.CLOSE);
        if(SubmissionAccess.canPlan(h))d.getDialogPane().getButtonTypes().add(2,plan);
        var access=SubmissionAccess.assess(h,source!=null,false);
        Node sendButton=d.getDialogPane().lookupButton(send);sendButton.setId("task-submit");
        // Keep the command visible; disabled actions have an explicit explanation.
        sendButton.setDisable(!access.enabled());
        Label sendReason=localizedLabel(access.explanation(),"muted");sendReason.setId("task-submit-reason");sendReason.setWrapText(true);body.getChildren().add(sendReason);taskWindows.put(h.id(),d);d.setOnHidden(e->taskWindows.remove(h.id(),d));for(var type:List.of(folder,plan,send)){Node button=d.getDialogPane().lookupButton(type);if(button!=null)button.addEventFilter(javafx.event.ActionEvent.ACTION,e->{e.consume();if(store!=profile)return;if(type==send)submitHomework(h);else if(type==folder){Path target=WorkspaceRules.subject(store.root.toFile(),h.subject()).toPath();show("Директории");go(target);stage.toFront();}else if(academic!=null)academic.planHomework(h.id());});}d.show();}

    private void submitHomework(Homework h){
        if(store==null){showNotice("Откройте профиль Орбиты");return;}
        for(var window:windows){
            if(window.store!=store)continue;
            var existing=window.submissionWindows.get(h.id());
            if(existing!=null){
                if(existing.getDialogPane().getScene().getWindow() instanceof Stage w){
                    w.setIconified(false);w.toFront();w.requestFocus();
                }
                return;
            }
        }
        if(AcademyPoll.submitting(store.root,h.id())){showNotice("Работа уже отправляется. Дождитесь ответа Академии.");return;}
        Homework fresh=all.stream().filter(x->x.id().equals(h.id())).findFirst().orElse(null);var access=SubmissionAccess.assess(fresh,source!=null,busy);if(!access.enabled()){showNotice(access.explanation());return;}
        var ws=store;
        var key=new DraftKey(ws.root,h.id());
        draftIO(key,()->{
            var drafts=new SubmissionDrafts(ws.root);
            return new DraftState(drafts,drafts.load(h.id()),!SubmissionHistory.unobserved(ws.root,h.id()).isEmpty());
        },state->{
            if(store!=ws)return;
            Homework task=all.stream().filter(x->x.id().equals(h.id())).findFirst().orElse(null);
            var decision=SubmissionAccess.assess(task,source!=null,busy);
            if(!decision.enabled()){showNotice(decision.explanation());return;}
            openSubmission(ws,task,state);
        });
    }
    private record DraftKey(Path root,String id){}
    private record DraftState(SubmissionDrafts drafts,SubmissionDrafts.Draft saved,boolean confirmed){}
    // FX-thread reservations include detached windows and nested confirmation dialogs.
    private static final Set<DraftKey> pendingDrafts=new HashSet<>();
    private <T> void draftIO(DraftKey key,Callable<T> job,Consumer<T> done){
        if(!pendingDrafts.add(key)){showNotice("Дождитесь обработки черновика");return;}
        // A final save on window close must survive JavaFX shutdown.
        Thread.ofPlatform().daemon(false).name("orbita-draft").start(()->{
            try{
                T result=job.call();
                Platform.runLater(()->{
                    try{if(!closed)done.accept(result);}
                    finally{pendingDrafts.remove(key);}
                });
            }catch(Exception ex){
                Platform.runLater(()->{pendingDrafts.remove(key);if(!closed)error(ex);});
            }
        });
    }
    private void openSubmission(WorkspaceStore ws,Homework h,DraftState state){
        var drafts=state.drafts();
        var saved=state.saved();
        if(state.confirmed()){
            if(h.status()!=HomeworkStatus.returned||!retryChecked.contains(h.id())){showNotice("Сервер уже подтвердил отправку. Дождитесь обновления статуса в Академии; повторная отправка заблокирована.");return;}
            if(!confirm("Работа возвращена?","Предыдущая сдача подтверждена сервером. Продолжайте только если в Академии действительно появилась новая отметка о возврате на доработку."))return;
        }
        if(saved.uncertain()){if(!retryChecked.contains(h.id())){showNotice("Предыдущая отправка не подтверждена. Сначала полностью обновите задания и проверьте статус в Академии.");return;}if(!confirm("Отправка не подтверждена","Предыдущая попытка могла быть принята. Вы проверили статус в Академии и хотите продолжить вручную?"))return;}
        Dialog<ButtonType> d=new Dialog<>();d.initModality(Modality.NONE);styleDialog(d);d.setTitle(UiLanguage.text("Отправить работу")+" — "+h.title());
        ListView<Path> files=new ListView<>();files.prefHeightProperty().bind(javafx.beans.binding.Bindings.createDoubleBinding(()->{
            double unit=UiDensity.from(root).controlHeight(theme.fontSize());
            return files.getItems().isEmpty()?unit*3.6+16:Math.min(4,files.getItems().size())*unit+20;
        },files.getItems(),root.getStyleClass(),root.styleProperty()));
        files.setMinHeight(Region.USE_PREF_SIZE);files.setId("submission-files");files.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);files.getStyleClass().add("zebra-list");files.setPlaceholder(localizedLabel("Перетащите файлы сюда или выберите их","muted"));files.setCellFactory(l->new ListCell<>(){protected void updateItem(Path path,boolean empty){super.updateItem(path,empty);setText(empty||path==null?null:path.getFileName().toString());setGraphic(empty||path==null?null:Icons.icon("file-text",18));setTooltip(empty||path==null?null:new Tooltip(path.toString()));}});files.setOnDragOver(e->{if(e.getDragboard().hasFiles())e.acceptTransferModes(TransferMode.COPY);e.consume();});files.setOnDragDropped(e->{boolean added=false;for(var file:e.getDragboard().getFiles()){Path path=file.toPath().toAbsolutePath().normalize();if(Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)&&!files.getItems().contains(path)){files.getItems().add(path);added=true;}}e.setDropCompleted(added);e.consume();});
        Button add=localizedButton("Добавить файлы","plus",()->{Path initial=WorkspaceRules.section(store.root.toFile(),h.subject(),true).toPath();
            for(Path file:chooseFiles(initial))if(!files.getItems().contains(file))files.getItems().add(file);});
        Button suggest=localizedButton("Подобрать файлы","search",()->work("Поиск работ…",()->AssignmentMatcher.find(ws.root,h,ws.boundPaths(h.id())),matches->{if(matches.isEmpty()){showNotice("Подходящие файлы не найдены");return;}Dialog<ButtonType> picker=new Dialog<>();styleDialog(picker);picker.setTitle("Подходящие файлы");ListView<AssignmentMatcher.Match> recommendations=new ListView<>();recommendations.getItems().setAll(matches);recommendations.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);picker.getDialogPane().setContent(new VBox(8,new Label("Выберите файлы для добавления к черновику"),recommendations));picker.getDialogPane().getButtonTypes().addAll(ButtonType.OK,ButtonType.CANCEL);if(picker.showAndWait().orElse(ButtonType.CANCEL)==ButtonType.OK)for(var match:recommendations.getSelectionModel().getSelectedItems())if(!files.getItems().contains(match.path()))files.getItems().add(match.path());}));
        Button remove=localizedButton("Убрать", "trash-2",()->files.getItems().removeAll(List.copyOf(files.getSelectionModel().getSelectedItems())));Button inspect=localizedButton("Просмотр","eye",()->{Path path=files.getSelectionModel().getSelectedItem();if(path!=null&&Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS))previewPath(path,"",true);});inspect.disableProperty().bind(files.getSelectionModel().selectedItemProperty().isNull());remove.disableProperty().bind(javafx.beans.binding.Bindings.isEmpty(files.getSelectionModel().getSelectedItems()));
        files.setOnMouseClicked(e->{
            if(e.getClickCount()!=2||e.getButton()!=MouseButton.PRIMARY)return;
            for(Node node=e.getPickResult().getIntersectedNode();node!=null&&node!=files;node=node.getParent())
                if(node instanceof ListCell<?> cell&&!cell.isEmpty()){inspect.fire();break;}
        });
        TextArea answer=new TextArea();UiLanguage.prompt(answer,"Текст ответа");answer.setPrefRowCount(4);answer.setWrapText(true);
        TextField hours=new TextField(),minutes=new TextField();hours.setPrefColumnCount(4);minutes.setPrefColumnCount(4);
        var rating=new javafx.beans.property.SimpleIntegerProperty(saved.rating());HBox stars=new HBox(8);stars.setAlignment(Pos.CENTER);for(int i=1;i<=5;i++){int n=i;Button star=new Button(rating.get()>=n?"★":"☆");star.setAccessibleText(n+" из 5");star.getStyleClass().add("review-star");star.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("selected"),rating.get()>=n);rating.addListener((o,a,b)->{star.setText(b.intValue()>=n?"★":"☆");star.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("selected"),b.intValue()>=n);});star.setOnAction(e->rating.set(n));stars.getChildren().add(star);}Set<Integer> tags=new LinkedHashSet<>(saved.tags());FlowPane chips=new FlowPane(6,6);String[] feedback={"Всё круто!","Всё понятно!","Скучно :( ","Задание слишком сложное","Мне нравится","Не понятно, но нужно было сделать","Задание слишком простое"};for(int i=0;i<feedback.length;i++){int id=i+1;ToggleButton chip=new ToggleButton(feedback[i]);chip.getStyleClass().add("review-chip");chip.setSelected(tags.contains(id));chip.setOnAction(e->{if(chip.isSelected())tags.add(id);else tags.remove(id);});chips.getChildren().add(chip);}TextArea comment=new TextArea(saved.comment());comment.setPrefRowCount(2);UiLanguage.prompt(comment,"Отзыв о задании (необязательно)");InlineExpander commentBlock=new InlineExpander("Оставить комментарий",comment,!saved.comment().isBlank(),()->theme,animations);for(String file:saved.files())try{files.getItems().add(Path.of(file));}catch(RuntimeException ignored){}answer.setText(saved.answer());timeField(hours,saved.hours(),"submission-hours");timeField(minutes,saved.minutes(),"submission-minutes");answer.setId("submission-answer");answer.getStyleClass().add("submission-response");comment.getStyleClass().add("submission-response");files.getStyleClass().add("submission-drop");VBox dropHint=new VBox(8,Icons.icon("file-up",36),localizedLabel("Перетащите файлы сюда или выберите их","muted"));dropHint.setAlignment(Pos.CENTER);dropHint.setOnMouseClicked(e->{if(e.getButton()==MouseButton.PRIMARY)add.fire();});files.setPlaceholder(dropHint);
        Label info=localizedLabel("Несколько файлов или TXT/CSV будут упакованы в ZIP. Файлы не изменяются.","muted");info.setWrapText(true);
        VBox content=new VBox(10,label(h.subject(),"muted"),label(h.title(),"section-title"),label("Срок сдачи: "+taskDate(h.due(),"—"),"muted"),localizedLabel("Вложения","section-title"),OrbitaFiles.selectionLayer(files),new FlowPane(8,8,add,remove,inspect,suggest),info,localizedLabel("Текстовый ответ",null),answer);
        Label ratingQuestion=localizedLabel("Насколько полученных знаний было достаточно для выполнения задания?",null);ratingQuestion.setWrapText(true);
        VBox feedbackContent=new VBox(10,row(localizedLabel("Часы",null),hours,localizedLabel("Минуты",null),minutes),ratingQuestion,stars,chips,commentBlock);
        ResponsiveTaskDetail submissionBody=new ResponsiveTaskDetail(content,feedbackContent);submissionBody.setId("submission-responsive");ScrollPane submissionScroll=new ScrollPane(submissionBody);submissionScroll.setFitToWidth(true);submissionScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);submissionScroll.setPrefViewportHeight(620);d.getDialogPane().setContent(submissionScroll);d.getDialogPane().setPrefWidth(590);
        ButtonType send=new ButtonType(UiLanguage.text("Отправить"),ButtonBar.ButtonData.OK_DONE);d.getDialogPane().getButtonTypes().addAll(send,ButtonType.CANCEL);
        Label requirements=new Label();requirements.setId("submission-requirements");
        requirements.setWrapText(true);requirements.getStyleClass().add("muted");
        feedbackContent.getChildren().add(requirements);
        bindSubmissionRequirements(d.getDialogPane().lookupButton(send),requirements,files,answer,hours,minutes,rating);
        var draft=new java.util.concurrent.atomic.AtomicReference<ru.javajournal.core.service.WorkSubmission.Form>();d.getDialogPane().lookupButton(send).addEventFilter(javafx.event.ActionEvent.ACTION,e->{try{if(store!=ws)throw new IllegalStateException("Профиль изменился");var currentTask=all.stream().filter(x->x.id().equals(h.id())).findFirst().orElse(null);var decision=SubmissionAccess.assess(currentTask,source!=null,busy);if(!decision.enabled())throw new IllegalStateException(decision.explanation());if(AcademyPoll.running(ws.root))throw new IllegalStateException("Дождитесь обновления заданий");if(rating.get()==0)throw new IllegalArgumentException("Выберите оценку задания");var duration=ru.javajournal.core.service.WorkSubmission.parseDuration(hours.getText(),minutes.getText());draft.set(new ru.javajournal.core.service.WorkSubmission.Form(h.id(),h.type(),List.copyOf(files.getItems()),answer.getText(),duration.hours(),duration.minutes(),rating.get(),List.copyOf(tags),comment.getText()));if(!confirm("Отправить работу",(currentTask.status()==HomeworkStatus.deleted?decision.explanation()+"\n\n":"")+"Отправить выбранные файлы и ответ в Академию ТОП?"))e.consume();}catch(RuntimeException ex){error(ex);e.consume();}});
        d.setOnHidden(event->{submissionWindows.remove(h.id());boolean sending=d.getResult()==send&&draft.get()!=null;var savedDraft=new SubmissionDrafts.Draft(files.getItems().stream().map(Path::toString).toList(),answer.getText(),hours.getText(),minutes.getText(),rating.get(),List.copyOf(tags),comment.getText(),saved.uncertain());
        draftIO(new DraftKey(ws.root,h.id()),()->{
            drafts.save(h.id(),savedDraft);
            return savedDraft;
        },stored->{
        if(!sending)return;
        // The confirmation dialog runs an event loop: a background sync can start
        // or change the current task/session while it is displayed.
        if(store!=ws||AcademyPoll.running(ws.root)||busy){showNotice("Черновик сохранён. Дождитесь завершения операции и повторите отправку.");return;}
        var currentTask=all.stream().filter(x->x.id().equals(h.id())).findFirst().orElse(null);
        var decision=SubmissionAccess.assess(currentTask,source!=null,false);
        if(!decision.enabled()){showNotice(decision.explanation());return;}
        var src=source;
        List<Homework> beforeSend=List.copyOf(all);
        if(!AcademyPoll.beginSubmission(ws.root,h.id())){
            showNotice("Черновик сохранён. Дождитесь завершения операции и повторите отправку.");return;
        }
        for(var window:windows)if(window.store==ws)window.retryChecked.remove(h.id());
        work("Отправка работы…",()->{
            var form=draft.get();
            try(var prepared=ru.javajournal.core.service.WorkSubmission.prepare(form)){
                if(state.confirmed())SubmissionHistory.observe(ws.root,h.id());
                var attempt=SubmissionHistory.capture(ws.root,form,prepared);
                var result=drafts.send(h.id(),savedDraft,()->src.submitPrepared(form,prepared));
                var updated=beforeSend.stream().map(a->!a.id().equals(h.id())?a:new Homework(a.id(),a.subject(),a.title(),a.description(),a.due(),a.teacher(),HomeworkStatus.review,a.grade(),a.teacherComment(),a.teacherFileUrl(),a.studentFileUrl(),a.teacherFileName(),a.studentFileName(),a.studentAnswer(),a.type(),a.teacherFiles(),a.studentFiles())).toList();
                boolean durable=true;
                try{attempt.accepted(result);ws.saveHomework(updated);drafts.remove(h.id());}catch(IOException ex){durable=false;}
                ChangeJournal.add(ws.root,"Работа отправлена",h.id());
                return new SubmissionOutcome(result,updated,durable);
            }finally{AcademyPoll.finishSubmission(ws.root,h.id());}
        },outcome->{
            var result=outcome.result();
            var accepted=outcome.tasks().stream().filter(task->task.id().equals(h.id())).findFirst().orElseThrow();
            for(var window:List.copyOf(windows)){
                if(window.store!=ws||window.closed)continue;
                window.all.replaceAll(task->task.id().equals(h.id())?accepted:task);
                if(window.academic!=null)window.academic.sync(window.all);
                window.fillSubjects();
            }
            String message="Работа принята сервером: "+result.submissionId()+(result.reviewSaved()?"":". Отзыв не сохранён. Не отправляйте работу повторно.")+(outcome.durable()?"":". Не удалось завершить локальную запись. Не отправляйте повторно; проверьте статус в Академии.");Alert a=new Alert(Alert.AlertType.INFORMATION,message,ButtonType.OK);styleDialog(a);a.setHeaderText(null);a.showAndWait();javafx.application.Platform.runLater(this::sync);},ex->{
            if(ex instanceof TopAcademySource.AuthException){
                showNotice("Сессия Академии истекла. Черновик сохранён; обновляем соединение. После обновления можно отправить работу снова.");
                Platform.runLater(this::sync);
            }else if(ex instanceof TopAcademySource.SubmissionRejectedException){
                showNotice(ex.getMessage()+" Черновик сохранён.");
            }else if(ex instanceof TopAcademySource.AccessDeniedException){
                showNotice("Академия отклонила отправку. Черновик сохранён. Проверьте доступ к заданию.");
            }else error(ex);
        });
        });
        });submissionWindows.put(h.id(),d);d.show();
    }

    private void downloadSelected(boolean mine){List<Homework> list=List.copyOf(tasks.getSelectionModel().getSelectedItems());if(list.isEmpty()){if(!confirm("Загрузки","Скачать вложения всех заданий текущего фильтра?"))return;list=List.copyOf(tasks.getItems());}download(list,mine);}
    private Node attachmentRows(Homework h,boolean mine){VBox rows=new VBox(5);var files=mine?h.studentFiles():h.teacherFiles();if(files.isEmpty())rows.getChildren().add(localizedLabel("Нет вложений","muted"));for(var a:files){Label name=new Label(a.name().isBlank()?"Вложение":a.name());name.setWrapText(true);HBox.setHgrow(name,Priority.ALWAYS);name.setMaxWidth(Double.MAX_VALUE);Path local=store==null?null:store.attachmentForDisplay(h,a,mine);Button action=local!=null&&Files.isRegularFile(local)?localizedButton("Просмотр","eye",()->previewPath(local)):localizedButton("Скачать","download",()->downloadOne(h,a,mine));rows.getChildren().add(row(Icons.icon("file-text"),name,action));}if(files.size()>1)rows.getChildren().add(localizedButton("Скачать все","download",()->download(List.of(h),mine)));return rows;}
    private void downloadOne(Homework h,Homework.Attachment a,boolean mine){if(store==null||busy)return;if(offlineProfile||source==null&&!Boolean.getBoolean("jw.demo")){UiLanguage.display(status,"Для загрузки войдите в Академию ТОП");return;}enqueueAttachment(h,a,mine);UiLanguage.display(status,"В очереди: 1");}
    private static final class DownloadBatch {int pending,downloaded,skipped,failed;final List<String> names=new ArrayList<>();DownloadBatch(int n){pending=n;}String summary(){return "Скачано: "+downloaded+"    Пропущено: "+skipped+"    Ошибок: "+failed+(names.isEmpty()?"":". Причины: "+String.join(", ",names.stream().limit(3).toList())+(names.size()>3?" и ещё "+(names.size()-3):""));}}
    private void enqueueAttachment(Homework h,Homework.Attachment a,boolean mine){enqueueAttachment(h,a,mine,new DownloadBatch(1));}
    private void enqueueAttachment(Homework h,Homework.Attachment a,boolean mine,DownloadBatch batch){var ws=store;var src=source;boolean r=rename.isSelected(),g=grouping.isSelected();Object gate=mutationGate;var outcome=new java.util.concurrent.atomic.AtomicReference<String>();var counted=new java.util.concurrent.atomic.AtomicBoolean();Runnable finished=()->{if(!counted.compareAndSet(false,true))return;String result=outcome.get();if(result==null)batch.failed++;else if(result.startsWith("Скачано:"))batch.downloaded++;else{batch.skipped++;batch.names.add(result);}if(--batch.pending==0&&!closed&&store==ws)showNotice(batch.summary());};DownloadCenter.Job job=DownloadCenter.INSTANCE.submit("Академия ТОП",a.name().isBlank()?h.title():a.name(),ws.root,()->{synchronized(gate){outcome.set(null);outcome.set(ws.download(src,h,a,mine,r,g));if(!outcome.get().startsWith("Скачано:"))DownloadCenter.skipped();return ws.attachmentPath(h,a,mine);}},p->{if(!closed&&store==ws){scan();scanSecond();}finished.run();},true);job.failed=e->{finished.run();if(!closed&&store==ws)status.setText(UiLanguage.text("Ошибка загрузки: ")+e.getMessage());};job.state.addListener((o,old,state)->{if(state==DownloadCenter.State.CANCELLED)finished.run();});}
    private void download(List<Homework> list,boolean mine){if(busy||store==null)return;if(offlineProfile||source==null&&!Boolean.getBoolean("jw.demo")){UiLanguage.display(status,"Для загрузки войдите в Академию ТОП");return;}int n=list.stream().mapToInt(h->(mine?h.studentFiles():h.teacherFiles()).size()).sum();if(n==0){UiLanguage.display(status,"Нет доступных вложений");return;}DownloadBatch batch=new DownloadBatch(n);for(var h:list)for(var a:mine?h.studentFiles():h.teacherFiles())enqueueAttachment(h,a,mine,batch);status.setText(UiLanguage.text("В очереди: ")+n);}
    private Node filesPage(){VBox v=base("Директории","Учебные материалы и ваши работы на диске");v.getChildren().remove(1);directoryPage=v;v.getStyleClass().add("files-page");v.setSpacing(8);UiLanguage.prompt(fileSearch,"Поиск в папке");fileSearch.setOnAction(e->globalSearch());fileSearch.setTooltip(UiLanguage.tooltip("Поиск в текущей папке. Enter — искать по всей рабочей среде."));fileSearch.setId("file-search");fileSearch.getStyleClass().add("file-search");sizeControl(fileSearch);fileSearch.setMinWidth(80);HBox.setHgrow(fileSearch,Priority.ALWAYS);HBox toolbar=fileNavigation=row(iconOnly("Назад","chevron-left",()->history(back,forward)),iconOnly("Вперёд","chevron-right",()->history(forward,back)),iconOnly("Вверх","arrow-up",()->{if(current!=null&&!current.equals(store.root))go(current.getParent());}));StackPane path=breadcrumbBar();HBox.setHgrow(path,Priority.ALWAYS);HBox.setHgrow(fileSearch,Priority.ALWAYS);fileSearch.setVisible(false);fileSearch.setManaged(false);Button searchToggle=iconOnly("Поиск в папке","search",()->{boolean show=!fileSearch.isVisible();fileSearch.setManaged(show);fileSearch.setVisible(show);if(show)fileSearch.requestFocus();else fileSearch.clear();});toolbar.getChildren().addAll(path,fileSearch,searchToggle);toolbar.setId("file-navigation");toolbar.getStyleClass().add("file-navigation");ScrollPane tabScroll=new ScrollPane(tabsBar);tabScroll.setFitToHeight(true);tabScroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);tabScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);tabScroll.setPrefViewportHeight(38);tabScroll.setMaxHeight(50);v.getChildren().addAll(tabScroll,toolbar);tabsBar.setAlignment(Pos.CENTER_LEFT);breadcrumbs.setAlignment(Pos.CENTER_LEFT);address.getStyleClass().add("muted");fileSort.getItems().addAll("Имя","Тип","Размер","Дата изменения");fileSort.setValue("Имя");fileSort.setId("file-sort");UiLanguage.choices(fileSort,key->key);UiLanguage.choices(groupingMode,key->key);UiLanguage.choices(tagFilter,key->Set.of("Все метки","Без метки","Зелёная","Жёлтая","Оранжевая","Синяя","Красная","Фиолетовая","Серая").contains(key)?key:null);sizeControl(fileSort);sizeControl(groupingMode);descending.setId("file-descending");fileSort.valueProperty().addListener((o,a,b)->scan(false));descending.selectedProperty().addListener((o,a,b)->scan(false));groupingMode.getItems().addAll("Без групп","По типу","По дате","По размеру","По имени");groupingMode.setValue("Без групп");groupingMode.valueProperty().addListener((o,a,b)->{collapsedGroups.clear();scan(false);renderFiles(lastEntries);renderSecond();});groupVisibility.setVisible(false);groupVisibility.managedProperty().bind(groupVisibility.visibleProperty());MorphMenuSkin.install(groupVisibility,()->theme,animations);groupVisibility.setOnShowing(e->refreshGroups());tagFilter.getItems().setAll("Все метки","Важно","На проверке","Выполнено","Сдать сегодня","Без метки");tagFilter.setValue("Все метки");sizeControl(tagFilter);tagFilter.valueProperty().addListener((o,a,b)->{renderFiles(lastEntries);renderSecond();});files.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);FileBrowserUi.list(files);files.getStyleClass().add("zebra-list");files.setCellFactory(l->new ListCell<>(){protected void updateItem(FileEntry item,boolean empty){super.updateItem(item,empty);setText(null);setPrefHeight(Region.USE_COMPUTED_SIZE);if(empty||item==null)setGraphic(null);else setGraphic(fileRow(item));pseudoClassStateChanged(CUT,!empty&&item!=null&&cut&&clipboard.contains(item.path()));} {setContentDisplay(ContentDisplay.GRAPHIC_ONLY);setOnMousePressed(e->{if(e.getButton()==MouseButton.SECONDARY&&!isEmpty()&&!isSelected())files.getSelectionModel().clearAndSelect(getIndex());});installDrag(this,()->isEmpty()?null:getItem());}});listSurface.getStyleClass().add("file-surface");listSurface.getChildren().setAll(fileHeader(),listLayer);VBox.setVgrow(listLayer,Priority.ALWAYS);listLayer.setMinHeight(0);files.setMinHeight(0);files.getSelectionModel().getSelectedItems().addListener((javafx.collections.ListChangeListener<FileEntry>)c->{if(!listSelectionBatch)updateFileSummary();});files.setOnMouseClicked(e->{if(e.getClickCount()==2)open();});tiles.getStyleClass().add("file-surface");tileScroll.getStyleClass().add("file-tile-scroll");tiles.setPadding(new Insets(10));tiles.setHgap(9);tiles.setVgap(9);tiles.setPrefTileWidth(166);tiles.setPrefTileHeight(124);tileScroll.setFitToWidth(true);tiles.attach(tileScroll);fileView.setFocusTraversable(true);fileView.getChildren().add(tileLayer);VBox.setVgrow(fileView,Priority.ALWAYS);MenuButton createMenu=UiLanguage.localized(new MenuButton("",Icons.icon("plus")),"Создать");sizeControl(createMenu);createMenu.setId("create-menu");MorphMenuSkin.install(createMenu,()->theme,animations);createMenu.setOnShowing(e->createMenu.getItems().setAll(creationItems()));createMenu.getItems().setAll(creationItems());
        selectionBar.setAlignment(Pos.CENTER_LEFT);selectionBar.getStyleClass().add("selection-bar");selectionBar.getChildren().addAll(fileSummary,localizedButton("Копировать","copy",()->clip(false)),localizedButton("Вырезать","scissors",()->clip(true)),localizedButton("В корзину","trash-2",this::trash),localizedButton("×",null,this::clearSelection));HBox.setHgrow(fileSummary,Priority.ALWAYS);fileSummary.setMaxWidth(Double.MAX_VALUE);selectionBar.setVisible(false);selectionBar.setManaged(false);
        fileView.addEventFilter(DragEvent.DRAG_OVER,e->{
            if(canDetachHere(e)){e.acceptTransferModes(TransferMode.MOVE);e.consume();}
        });
        fileView.addEventFilter(DragEvent.DRAG_DROPPED,e->{
            if(!canDetachHere(e))return;
            DirectoryTab moving=tabDragged;
            tabDragOwner=null;tabDragged=null;
            e.setDropCompleted(true);e.consume();
            Platform.runLater(()->detachTab(moving));
        });
        splitView=new SplitPane(fileView);splitView.getStyleClass().add("file-split");VBox.setVgrow(splitView,Priority.ALWAYS);
        VBox area=new VBox(4,splitView,selectionBar);VBox.setVgrow(splitView,Priority.ALWAYS);selectionBar.setMaxHeight(Region.USE_PREF_SIZE);VBox.setVgrow(area,Priority.ALWAYS);v.getChildren().addAll(fileActions(createMenu),area);fileSummary.getStyleClass().add("muted");installMarquee();fileSearch.textProperty().addListener((o,a,b)->{if(!b.isEmpty()){fileSearch.setManaged(true);fileSearch.setVisible(true);}scan(false);});fileView.addEventFilter(KeyEvent.KEY_PRESSED,e->{if(stage.getScene().getFocusOwner() instanceof TextInputControl||e.getTarget() instanceof TextInputControl||pendingRename!=null)return;if(e.getCode()==KeyCode.ENTER&&e.isAltDown())properties();else if(e.getCode()==KeyCode.ENTER)open();else if(e.getCode()==KeyCode.F2)renameFile(false);else if(e.getCode()==KeyCode.DELETE)trash();else if(e.isShortcutDown()&&e.getCode()==KeyCode.A)selectAllFiles();else if(e.getCode()==KeyCode.SPACE)previewFile();else if(e.getCode()==KeyCode.ESCAPE)clearSelection();else if(e.getCode()==KeyCode.F5)scan();else if(e.isShortcutDown()&&e.getCode()==KeyCode.Z)undo(false);else if(e.isShortcutDown()&&e.getCode()==KeyCode.Y)undo(true);else if(e.isShortcutDown()&&e.getCode()==KeyCode.TAB&&!directoryTabs.isEmpty())switchTab((activeTab+1)%directoryTabs.size());else if(e.isShortcutDown()&&e.getCode()==KeyCode.T&&e.isShiftDown())reopenTab();else if(e.isShortcutDown()&&e.getCode()==KeyCode.T)newTab(current);else if(e.isShortcutDown()&&e.getCode()==KeyCode.W)closeTab(activeTab);else if(e.isShortcutDown()&&e.getCode()==KeyCode.N&&e.isShiftDown())newWindow(current);else if(e.isShortcutDown()&&e.getCode()==KeyCode.N)createMenu.show();else if(e.isShortcutDown()&&e.getCode()==KeyCode.F){fileSearch.setVisible(true);fileSearch.setManaged(true);fileSearch.requestFocus();}else if(e.isAltDown()&&e.getCode()==KeyCode.LEFT)history(back,forward);else if(e.isAltDown()&&e.getCode()==KeyCode.RIGHT)history(forward,back);else if(e.isAltDown()&&e.getCode()==KeyCode.UP&&current!=null&&!current.equals(store.root))go(current.getParent());else if(e.isShortcutDown()&&e.getCode()==KeyCode.C)clip(false);else if(e.isShortcutDown()&&e.getCode()==KeyCode.X)clip(true);else if(e.isShortcutDown()&&e.getCode()==KeyCode.V)paste();else return;e.consume();});fileView.setOnContextMenuRequested(e->{Node n=e.getPickResult().getIntersectedNode();boolean item=false;for(Node x=n;x!=null&&x!=fileView;x=x.getParent()){if(x instanceof ToggleButton t&&t.getUserData() instanceof Path||x instanceof ListCell<?> c&&!c.isEmpty()){item=true;break;}}if(!item)clearSelection();showContext(e.getScreenX(),e.getScreenY());e.consume();});fileView.setOnDragOver(e->acceptDrag(e,current));fileView.setOnDragDropped(e->drop(e,current));return v;}
    private Button iconOnly(String title,String icon,Runnable action){Button b=localizedButton(title,icon,action);sizeControl(b);b.setAccessibleText(title);b.setTooltip(UiLanguage.tooltip(title));b.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);b.getStyleClass().add("file-tool");return b;}
    private MenuButton compactMenu(String title,String icon){MenuButton m=new MenuButton("",Icons.icon(icon,18));m.setAccessibleText(title);m.setTooltip(UiLanguage.tooltip(title));m.getStyleClass().add("file-tool");m.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);MorphMenuSkin.install(m,()->theme,animations);return m;}
    private void fileMode(boolean tilesMode){if(tileMode==tilesMode)return;finishMarquee();List<Path> sel=chosen();tileMode=tilesMode;prefs.putBoolean("file.tileMode",tileMode);tileSelection.clear();tileSelection.addAll(sel);files.getSelectionModel().clearSelection();for(FileEntry f:lastEntries)if(sel.contains(f.path()))files.getSelectionModel().select(f);renderFiles(lastEntries);renderSecond();}
    private Menu importMenu(){Menu m=new Menu("Импорт");m.setGraphic(Icons.icon("file-up",16));m.getItems().addAll(menu("Файлы",this::importFiles),menu("Папка",this::importFolder));return m;}
    private HBox fileActions(MenuButton create){MenuButton sort=compactMenu("Сортировка","arrow-down-up"),filter=compactMenu("Фильтры и группы","funnel"),more=compactMenu("Дополнительные действия","ellipsis");sort.setId("file-sort-menu");sort.setOnShowing(e->{sort.getItems().clear();for(String key:fileSort.getItems()){RadioMenuItem mi=new RadioMenuItem(UiLanguage.text(key));mi.setSelected(key.equals(fileSort.getValue()));mi.setOnAction(a->fileSort.setValue(key));sort.getItems().add(mi);}CheckMenuItem desc=new CheckMenuItem(UiLanguage.text("По убыванию"));desc.setSelected(descending.isSelected());desc.setOnAction(a->descending.setSelected(desc.isSelected()));sort.getItems().addAll(new SeparatorMenuItem(),desc);});filter.setOnShowing(e->{filter.getItems().clear();Menu tags=new Menu("Метки"),groups=new Menu("Группировка");for(String key:tagFilter.getItems()){RadioMenuItem mi=new RadioMenuItem(UiLanguage.text(key));mi.setSelected(key.equals(tagFilter.getValue()));mi.setOnAction(a->tagFilter.setValue(key));tags.getItems().add(mi);}for(String key:groupingMode.getItems()){RadioMenuItem mi=new RadioMenuItem(UiLanguage.text(key));mi.setSelected(key.equals(groupingMode.getValue()));mi.setOnAction(a->groupingMode.setValue(key));groups.getItems().add(mi);}Menu cols=new Menu("Колонки");for(int i=1;i<4;i++){final int index=i;CheckMenuItem mi=new CheckMenuItem(UiLanguage.text(new String[]{"Имя","Тип","Размер","Дата изменения"}[i]));mi.setSelected(columnVisible[i].get());mi.setOnAction(a->{columnVisible[index].set(mi.isSelected());prefs.putBoolean("file.column.visible."+index,mi.isSelected());});cols.getItems().add(mi);}filter.getItems().addAll(tags,groups,cols);});more.getItems().addAll(importMenu(),menu("Обновить (F5)",this::scan),menu("Проводник",()->external(current)));if(WindowsRecycleBin.supported())more.getItems().add(menu("Корзина Windows",this::recycleBin));ViewModeSwitch modesBox=new ViewModeSwitch(tileMode,animations::enabled,this::fileMode);fileGridMode=modesBox.grid;fileListMode=modesBox.list;Region gap=new Region();HBox.setHgrow(gap,Priority.ALWAYS);HBox bar=row(create,gap,sort,filter,groupVisibility,modesBox,iconOnly("Две панели","columns-2",this::toggleSecond),more);bar.setId("file-sorting");bar.getStyleClass().add("file-actions");return bar;}
    private void column(Region node,int index){FileBrowserUi.column(node,index,files,root,()->theme,columnVisible);}
    private HBox fileHeader(){String[] names=FileBrowserUi.COLUMNS.toArray(String[]::new);HBox head=FileBrowserUi.header();for(int i=0;i<4;i++){final int index=i;if(i>0)columnVisible[i].set(prefs.getBoolean("file.column.visible."+i,true));Button b=localizedButton(names[i],null,()->{if(names[index].equals(fileSort.getValue()))descending.setSelected(!descending.isSelected());else {descending.setSelected(false);fileSort.setValue(names[index]);}});b.getStyleClass().add("file-column-title");Runnable title=()->FileBrowserUi.sortTitle(b,names[index],names[index].equals(fileSort.getValue()),descending.isSelected());fileSort.valueProperty().addListener((o,a,c)->title.run());descending.selectedProperty().addListener((o,a,c)->title.run());title.run();StackPane cell=new StackPane(b);b.setMaxWidth(Double.MAX_VALUE);StackPane.setAlignment(b,Pos.CENTER_LEFT);column(cell,i);head.getChildren().add(cell);}return head;}
    private Node coloredFileIcon(FileEntry f,int size){Node icon=Icons.icon(fileIcon(f),size);if(colorIcons)icon.setStyle("-jw-text:"+typeColor(f)+";-jw-accent:"+typeColor(f)+";");return icon;}
    private HBox fileRow(FileEntry f){return FileBrowserUi.details(coloredFileIcon(f,18),f,this::column);}
    private MenuItem menu(String text,Runnable r){MenuItem m=new MenuItem(text);m.setOnAction(e->{try{r.run();}catch(Exception x){error(x);}});return m;}
    private void scan(){scan(true);}
    private void scan(boolean force){if(current==null||closed)return;directoryIndex.keep(current,secondPath);if(monitor!=null)monitor.watch(current,secondPath);if(marqueeDragging){scanAgain=true;return;}if(pendingRename!=null)return;if(scanning){scanAgain=true;return;}long scanStart=System.nanoTime();long token=++revision;scanning=true;Path dir=current;WorkspaceStore ws=store;String q=fileSearch.getText().toLowerCase(Locale.ROOT);String order=fileSort.getValue();boolean desc=descending.isSelected();String group=groupingMode.getValue();Thread.ofVirtual().start(()->{try{checked(ws,dir);List<FileEntry> entries=directoryIndex.read(dir,q,groupComparator(group).thenComparing(fileComparator(order,desc)),force,new DirectoryIndex.SortKey(group,order,desc));Platform.runLater(()->{scanning=false;if(closed)return;if(token!=revision||ws!=store||!dir.equals(current)||!q.equals(fileSearch.getText().toLowerCase(Locale.ROOT))||!Objects.equals(order,fileSort.getValue())||desc!=descending.isSelected()||!Objects.equals(group,groupingMode.getValue())){scanAgain=false;scan();return;}if(!address.isFocused())address.setText(dir.toString());if(marqueeDragging){scanAgain=true;return;}if(pendingRename!=null){scanAgain=false;return;}if(!entries.equals(lastEntries))renderFiles(entries);if(animateDirectory){animateDirectory=false;animations.folder(fileView,slideDirection);slideDirection=1;}PerformanceMetrics.preview(PerformancePolicy.mode(),"folder",scanStart);if(scanAgain){scanAgain=false;scan();}scanSecond(force);});}catch(Exception e){Platform.runLater(()->{scanning=false;if(closed)return;if(token!=revision||ws!=store||!dir.equals(current)){scanAgain=false;scan();return;}if(marqueeDragging){scanAgain=true;return;}scanAgain=false;status.setText(UiLanguage.text("Не удалось прочитать папку: ")+e.getMessage());renderFiles(List.of());});}});}
    private void renderFiles(List<FileEntry> entries){Set<Path> selection=new HashSet<>(tabRestoreSelection.isEmpty()?chosen():tabRestoreSelection);tabRestoreSelection=List.of();lastEntries=List.copyOf(entries);boolean grouped=!Objects.toString(groupingMode.getValue(),"Без групп").equals("Без групп");groupVisibility.setVisible(grouped);entries=grouped?entries.stream().filter(f->!collapsedGroups.contains(groupName(f,groupingMode.getValue()))).toList():entries;entries=filterTags(entries);visibleEntries=List.copyOf(entries);listSelectionBatch=true;try{if(!files.getItems().equals(entries))files.getItems().setAll(entries);if(!tileMode){Set<Integer> selectedRows=new TreeSet<>();for(int i=0;i<entries.size();i++)if(selection.contains(entries.get(i).path()))selectedRows.add(i);RangeSelection.applySelection(files.getSelectionModel(),selectedRows);}}finally{listSelectionBatch=false;}tileSelection.clear();for(FileEntry f:entries)if(selection.contains(f.path()))tileSelection.add(f.path());Map<Path,String> tags=store==null||!tileMode?Map.of():store.tagsForListing();if(tileMode){double tw=Math.round(166*tileScale),th=Math.max(tw,Math.ceil(66+theme.fontSize()*3.8));tiles.setPrefTileWidth(tw);tiles.setPrefTileHeight(th);tiles.setItems(entries,f->{ToggleButton t=new ToggleButton();t.setAccessibleText(f.name());t.getStyleClass().add("file-tile");Label name=new Label(f.name());name.getStyleClass().add("file-name");name.setWrapText(true);name.setTextOverrun(OverrunStyle.ELLIPSIS);name.setPrefHeight(Math.ceil(theme.fontSize()*2.3));name.setPrefWidth(142);name.setMaxWidth(142);name.setMinHeight(Region.USE_PREF_SIZE);name.setMaxHeight(Region.USE_PREF_SIZE);name.setAlignment(Pos.TOP_CENTER);name.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);Node fileGraphic=Icons.icon(fileIcon(f),(int)Math.round(32*tileScale));if(colorIcons)fileGraphic.setStyle("-jw-text:"+typeColor(f)+";-jw-accent:"+typeColor(f)+";");VBox graphic=new VBox(4,fileGraphic,name);String meta=f.folder()?"Папка":formatSize(f.size());if(grouped)meta=groupName(f,groupingMode.getValue())+"    "+meta;String tag=tags.get(f.path());Label detail=label(meta,"muted");detail.setStyle("-fx-font-size: 0.85em;");if(tag!=null){String tc=switch(tag){case "Важно"->"#d77d7d";case "Для сдачи"->"#77b6a4";case "На проверке"->"#dca36d";case "Выполнено"->"#8bb59b";case "Сдать сегодня"->"#d6cb81";default->tag.matches("custom:#[0-9a-fA-F]{6}:.+")?tag.substring(7,14):theme.accent();};graphic.getChildren().addAll(detail,tagIndicator(tag,tc));}else graphic.getChildren().add(detail);graphic.setAlignment(Pos.CENTER);graphic.setMouseTransparent(true);t.setGraphic(graphic);t.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);name.setPrefWidth(tw-24);name.setMaxWidth(tw-24);name.setText(TileNameCache.fit(f.name(),f.folder(),tw-28,theme.fontSize()));t.setPrefSize(tw,th);t.setMinSize(tw,th);t.setMaxSize(tw,th);t.setUserData(f.path());t.pseudoClassStateChanged(CUT,cut&&clipboard.contains(f.path()));t.setTooltip(new Tooltip(f.name()));t.setSelected(tileSelection.contains(f.path()));t.addEventFilter(MouseEvent.MOUSE_PRESSED,e->{if(e.getButton()==MouseButton.MIDDLE&&f.folder()){newTab(f.path());e.consume();return;}if(e.getButton()==MouseButton.PRIMARY){if(pendingRename!=null&&pendingRename.equals(f.path()))return;t.requestFocus();e.consume();}else if(e.getButton()==MouseButton.SECONDARY&&!tileSelection.contains(f.path())){tileSelection.clear();tileSelection.add(f.path());selectionAnchor=f.path();syncTileSelection();}});
        animations.hover(t);t.setOnAction(e->selectTile(f.path(),false,false));t.setOnMouseClicked(e->{if(e.getButton()==MouseButton.PRIMARY){if(pendingRename!=null&&pendingRename.equals(f.path()))return;selectTile(f.path(),e.isShortcutDown(),e.isShiftDown());if(e.getClickCount()==2)openPath(f.path());e.consume();}});installDrag(t,()->f);if(f.folder()||fileIcon(f).equals("file-image"))t.getProperties().put("orbita.presentation",filePresentation.request(f.path(),f.modified(),f.size(),f.folder(),!f.folder(),details->{if(!tiles.getChildren().contains(t))return;if(details.count()!=null)detail.setText(details.count());if(details.thumbnail()!=null){var iv=new javafx.scene.image.ImageView(details.thumbnail());iv.setPreserveRatio(true);iv.setFitWidth(Math.min(tw-24,85*tileScale));iv.setFitHeight(44*tileScale);graphic.getChildren().set(0,iv);}}));return t;},List.of(theme,tileScale,colorIcons,Objects.toString(groupingMode.getValue(),""),tags));syncTileSelection();for(Node node:tiles.getChildren())node.pseudoClassStateChanged(CUT,cut&&clipboard.contains(node.getUserData()));if(!fileView.getChildren().contains(tileLayer))fileView.getChildren().setAll(tileLayer);}else{tiles.setItems(List.of(),null);if(!fileView.getChildren().contains(listSurface))fileView.getChildren().setAll(listSurface);}if(fileGridMode!=null){fileGridMode.setSelected(tileMode);fileListMode.setSelected(!tileMode);}updateFileSummary();if(renameAfterScan!=null){Path p=renameAfterScan;renameAfterScan=null;beginInlineRename(p);}}
    static Comparator<FileEntry> fileComparator(String order,boolean descending){
        return FileBrowserUi.order(order,descending);
    }
    private static String fileIcon(FileEntry f){return FileGlyphs.role(f.name(),f.folder());}
    private void selectTile(Path p,boolean toggle,boolean range){
        if(range&&selectionAnchor!=null){List<Path> ordered=visibleEntries.stream().map(FileEntry::path).toList();int a=ordered.indexOf(selectionAnchor),b=ordered.indexOf(p);if(a>=0&&b>=0){if(!toggle)tileSelection.clear();tileSelection.addAll(ordered.subList(Math.min(a,b),Math.max(a,b)+1));syncTileSelection();return;}}
        if(!toggle){tileSelection.clear();tileSelection.add(p);}else if(!tileSelection.remove(p))tileSelection.add(p);selectionAnchor=p;syncTileSelection();
    }
    private void syncTileSelection(){for(Node n:tiles.getChildren())((ToggleButton)n).setSelected(tileSelection.contains(n.getUserData()));updateFileSummary();}
    private void selectAllFiles(){if(tileMode){tileSelection.clear();visibleEntries.forEach(f->tileSelection.add(f.path()));syncTileSelection();}else files.getSelectionModel().selectAll();}
    private void updateFileSummary(){Set<Path> selection=new HashSet<>(chosen());long size=lastEntries.stream().filter(f->selection.contains(f.path())&&!f.folder()).mapToLong(FileEntry::size).sum();fileSummary.setText(selection.isEmpty()?"":"Выбрано: "+selection.size()+"    "+formatSize(size));boolean visible=!selection.isEmpty();if(marqueeDragging)return;if(animations.targetVisible(selectionBar)!=visible){animations.visibility(selectionBar,visible,180,5);if(footer!=null)StackPane.setMargin(footer,new Insets(0,20,visible?80:20,20));}}
    private StackPane breadcrumbBar(){ScrollPane s=new ScrollPane(breadcrumbs);s.setFitToHeight(true);s.setVbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);s.setHbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);s.setId("file-breadcrumbs");s.getStyleClass().add("breadcrumb-bar");s.setPrefViewportHeight(28);addressInput.setVisible(false);addressInput.setManaged(false);sizeControl(addressInput);addressInput.setOnAction(e->{try{Path target=Path.of(addressInput.getText());if(!target.isAbsolute())target=store.root.resolve(target);checked(store,target);if(!Files.isDirectory(target))throw new IOException("Это не каталог");go(target);endAddress();}catch(Exception x){error(x);}});addressInput.setOnKeyPressed(e->{if(e.getCode()==KeyCode.ESCAPE){endAddress();e.consume();}});addressStack=new StackPane(s,addressInput);addressStack.getStyleClass().add("address-active");addressStack.minHeightProperty().bind(controlHeight);addressStack.prefHeightProperty().bind(controlHeight);addressStack.maxHeightProperty().bind(controlHeight);s.setFitToWidth(true);return addressStack;}
    private void updateBreadcrumbs(){if(current!=null&&store!=null){buildBreadcrumbs(breadcrumbs,current,this::go,this::editAddress);addressInput.setText(current.toString());}}
    private void buildBreadcrumbs(HBox bar,Path folder,Consumer<Path> navigate,Runnable edit){bar.getChildren().clear();if(store==null||folder==null)return;Path path=store.root;List<Path> parts=new ArrayList<>();parts.add(path);for(Path part:store.root.relativize(folder)){if(!part.toString().isEmpty()){path=path.resolve(part);parts.add(path);}}for(Path dest:parts){Button b=button(dest.equals(store.root)?UiLanguage.text("Корень"):dest.getFileName().toString(),null,()->navigate.accept(dest));b.setTooltip(new Tooltip(dest.toString()));b.setMaxWidth(200);spring(b,()->dest,()->navigate.accept(dest));{MenuButton children=new MenuButton();HBox segment=FileBrowserUi.segment(b,children,()->theme,animations);children.getItems().setAll(UiLanguage.localized(new MenuItem(),"Загрузка…"));children.setOnShowing(e->{var ws=store;children.getItems().setAll(UiLanguage.localized(new MenuItem(),"Загрузка…"));Thread.ofVirtual().start(()->{try{checked(ws,dest);List<Path> dirs;try(var stream=Files.list(dest)){dirs=stream.filter(x->DirectoryListing.visibleName(x.getFileName().toString())&&Files.isDirectory(x,LinkOption.NOFOLLOW_LINKS)).sorted().limit(100).toList();}Platform.runLater(()->{if(ws!=store||!children.isShowing())return;children.getItems().setAll(dirs.stream().map(x->menu(x.getFileName().toString(),()->navigate.accept(x))).toList());if(dirs.isEmpty()){MenuItem empty=UiLanguage.localized(new MenuItem(),"Нет вложенных папок");empty.setDisable(true);children.getItems().add(empty);}});}catch(IOException ignored){}});});bar.getChildren().add(segment);}}Region fill=new Region();HBox.setHgrow(fill,Priority.ALWAYS);fill.setMinWidth(12);fill.setOnMouseClicked(e->edit.run());bar.getChildren().add(fill);Button editButton=localizedButton("", "pencil",edit);editButton.setAccessibleText("Ввести адрес (Ctrl+L)");editButton.setTooltip(new Tooltip(folder.toString()));editButton.getStyleClass().add("breadcrumb");bar.getChildren().add(editButton);}
    private void editAddress(){if(current==null||addressStack==null)return;addressInput.setText(current.toString());addressInput.setManaged(true);addressInput.setVisible(true);addressStack.getChildren().getFirst().setVisible(false);addressInput.requestFocus();addressInput.selectAll();}
    private void endAddress(){addressInput.setVisible(false);addressInput.setManaged(false);addressStack.getChildren().getFirst().setVisible(true);fileView.requestFocus();}
    private void sizeControl(Region c){c.minHeightProperty().bind(controlHeight);c.prefHeightProperty().bind(controlHeight);c.maxHeightProperty().bind(controlHeight);c.getStyleClass().add("uniform-control");if(c instanceof ComboBox<?> combo)MorphComboSkin.install(combo,()->theme,animations);}
    private void spring(Node node,java.util.function.Supplier<Path> target,Runnable enter){node.setOnDragOver(e->{Path p=target.get();if(acceptDrag(e,p)&&isInternalDrag(e)){if(springTarget!=node){cancelSpring();springTarget=node;node.pseudoClassStateChanged(DROP,true);springTimer.setOnFinished(a->{if(springTarget==node&&!dragged.isEmpty()){cancelSpring();enter.run();}});springTimer.playFromStart();}}});node.setOnDragExited(e->{if(springTarget==node)cancelSpring();});node.setOnDragDropped(e->{cancelSpring();drop(e,target.get());});}
    private void finishDrag(){dragged=List.of();dragStore=null;dragToken=null;windows.forEach(FxWorkspace::cancelSpring);}
    private void beginDrag(Node node,List<Path> items){if(busy||items.isEmpty()||items.stream().anyMatch(this::protectedFolder))return;Dragboard db=node.startDragAndDrop(TransferMode.COPY_OR_MOVE);ClipboardContent payload=new ClipboardContent();payload.putFiles(items.stream().map(Path::toFile).toList());String token=UUID.randomUUID().toString();payload.put(JW_DRAG,token);if(db.setContent(payload)){dragged=List.copyOf(items);dragStore=store;dragToken=token;}}
    private void cancelSpring(){springTimer.stop();if(springTarget!=null)springTarget.pseudoClassStateChanged(DROP,false);springTarget=null;}
    private boolean isInternalDrag(DragEvent e){return dragStore==store&&!dragged.isEmpty()&&dragToken!=null&&dragToken.equals(e.getDragboard().getContent(JW_DRAG));}
    private void installDrag(Node node,java.util.function.Supplier<FileEntry> entry){
        node.setOnDragDetected(e->{FileEntry f=entry.get();if(f==null||busy||protectedFolder(f.path()))return;if(!chosen().contains(f.path())){if(tileMode)selectTile(f.path(),false,false);else files.getSelectionModel().clearAndSelect(files.getItems().indexOf(f));}List<Path> items=chosen();if(items.stream().anyMatch(this::protectedFolder))return;
            beginDrag(node,items);e.consume();});
        node.setOnDragOver(e->{FileEntry f=entry.get();if(f!=null&&f.folder()){boolean accepted=acceptDrag(e,f.path());node.pseudoClassStateChanged(DROP,accepted);if(accepted&&isInternalDrag(e)&&springTarget!=node){cancelSpring();springTarget=node;springTimer.setOnFinished(a->{if(springTarget==node&&!dragged.isEmpty()){cancelSpring();go(f.path());}});springTimer.playFromStart();}e.consume();}});node.setOnDragExited(e->{node.pseudoClassStateChanged(DROP,false);if(springTarget==node)cancelSpring();});node.setOnDragDropped(e->{cancelSpring();node.pseudoClassStateChanged(DROP,false);FileEntry f=entry.get();if(f!=null&&f.folder())drop(e,f.path());});node.setOnDragDone(e->{finishDrag();node.pseudoClassStateChanged(DROP,false);});
    }
    private boolean acceptDrag(DragEvent e,Path target){if(busy||target==null)return false;if(RepositoryBrowser.remoteDrag(e)){e.acceptTransferModes(TransferMode.COPY);e.consume();return true;}if(!e.getDragboard().hasFiles())return false;boolean internal=isInternalDrag(e);if(internal&&dragged.stream().anyMatch(target::startsWith))return false;e.acceptTransferModes(internal?TransferMode.COPY_OR_MOVE:new TransferMode[]{TransferMode.COPY});e.consume();return true;}
    private void drop(DragEvent e,Path target){cancelSpring();if(!busy&&target!=null&&store!=null&&RepositoryBrowser.remoteDrag(e)){e.setDropCompleted(RepositoryBrowser.dropRemote(e,store.root,target));e.consume();return;}if(busy||target==null||!e.getDragboard().hasFiles()){e.setDropCompleted(false);e.consume();return;}boolean internal=isInternalDrag(e);List<Path> items=internal?List.copyOf(dragged):e.getDragboard().getFiles().stream().map(File::toPath).toList();boolean move=internal&&e.getTransferMode()==TransferMode.MOVE;
        if(internal&&items.stream().anyMatch(target::startsWith)){e.setDropCompleted(false);e.consume();return;}
        if(move&&items.stream().anyMatch(this::generatedFolder)&&!confirm("Перемещение","Стандартные учебные папки могут быть созданы снова. Продолжить?")){e.setDropCompleted(false);e.consume();return;}
        var ws=store;work(move?"Перемещение…":"Копирование…",()->{if(internal)return FileOperations.transfer(ws,target,items,move,operations);checked(ws,target);for(Path p:items){Path dst=Disk.unique(target,WorkspaceRules.safeName(p.getFileName().toString()));Disk.copy(p,dst);operations.created(dst);}return null;},r->{scan();scanSecond();if(r!=null){if(!r.errors().isEmpty())error(new IOException(r.message()));else status.setText(r.message());}});e.setDropCompleted(true);e.consume();if(internal)finishDrag();
    }
    static Path selectedAttachment(Path path)throws IOException{
        Path exact=path.toAbsolutePath().normalize();
        if(!Files.isRegularFile(exact,LinkOption.NOFOLLOW_LINKS)||!Files.isReadable(exact))
            throw new IOException("Вложение перемещено или недоступно");
        return exact;
    }
    private void previewFile(){if(quickDialog!=null&&quickDialog.isShowing()){quickDialog.close();return;}if(chosen().size()!=1||busy)return;previewPath(chosen().getFirst());}
    private void previewPath(Path path){previewPath(path,"");}
    private void previewPath(Path path,String pdfPassword){previewPath(path,pdfPassword,false);}
    private void previewPath(Path path,String pdfPassword,boolean attachment){if(busy||store==null)return;long measuredStart=System.nanoTime();var measuredMode=PerformancePolicy.mode();if(quickDialog!=null&&quickDialog.isShowing())quickDialog.close();var ws=store;String ext=extension(path).toLowerCase(Locale.ROOT);boolean image=Set.of(".png",".jpg",".jpeg",".gif",".bmp").contains(ext);boolean text=Set.of(".txt",".md",".csv",".py",".java",".js",".json",".xml",".html",".css",".sql").contains(ext);
        
        Dialog<ButtonType> d=new Dialog<>();if(ext.equals(".zip"))d.initModality(Modality.NONE);styleDialog(d);d.setTitle(path.getFileName().toString());quickDialog=d;previewPath=path;
        DialogPane pane=d.getDialogPane();pane.getStyleClass().add("quick-preview");pane.getButtonTypes().add(ButtonType.CLOSE);pane.setPrefSize(ext.equals(".wav")||ext.equals(".mp3")?660:940,ext.equals(".wav")||ext.equals(".mp3")?310:680);
        ProgressIndicator loading=new ProgressIndicator();loading.setMaxSize(28,28);VBox placeholder=new VBox(12,loading,new Label("Подготовка предпросмотра…"));placeholder.setAlignment(Pos.CENTER);pane.setContent(placeholder);
        var pending=new java.util.concurrent.atomic.AtomicReference<Thread>();d.setOnHidden(e->{Thread t=pending.getAndSet(null);if(t!=null)t.interrupt();if(quickDialog==d)quickDialog=null;});
        pane.addEventFilter(KeyEvent.KEY_PRESSED,e->{if(pane.getContent()==placeholder&&(e.getCode()==KeyCode.ESCAPE||e.getCode()==KeyCode.SPACE)){d.close();e.consume();}});
        java.util.concurrent.Callable<Object> job=()->{
            Path f=attachment?selectedAttachment(path):checked(ws,path);
            if(Set.of(".docx",".xlsx",".xls",".pptx").contains(ext)){try{return OfficePreview.read(f,ext);}catch(IOException ex){return "Структурированный просмотр недоступен: "+ex.getMessage()+"\n\n"+PreviewData.read(f,ext);}}if(ext.equals(".pdf")){try{return PdfPreview.raster(f,1,1400,pdfPassword);}catch(PdfPreview.PasswordRequired ex){return ex;}catch(IOException ex){return "PDF: "+ex.getMessage();}}if(Set.of(".wav",".mp3",".mp4").contains(ext)&&Files.isRegularFile(f))return new MediaSource(f);if(image)return ImagePreviewData.read(f);if(ext.equals(".svg"))return SvgPreview.read(f);if(ext.equals(".zip"))return ArchivePreview.read(f);if(text&&!ext.equals(".md"))return TextPreviewView.Data.read(f);return PreviewData.read(f,ext);};
        Consumer<Object> render=value->{if(!d.isShowing()||quickDialog!=d)return;if(value instanceof PdfPreview.PasswordRequired){PasswordField field=new PasswordField();UiLanguage.prompt(field,"Пароль PDF");Button retry=localizedButton("Открыть",null,()->{String password=field.getText();field.clear();d.close();previewPath(path,password,attachment);});field.setOnAction(e->retry.fire());pane.setContent(new VBox(12,new Label(pdfPassword.isEmpty()?"Документ защищён паролем":"Пароль не подходит"),field,retry));field.requestFocus();return;}if(value instanceof OfficePreview.Document office){var visual=Screen.getScreensForRectangle(stage.getX(),stage.getY(),Math.max(1,stage.getWidth()),Math.max(1,stage.getHeight())).stream().findFirst().orElse(Screen.getPrimary()).getVisualBounds();d.getDialogPane().setPrefWidth(Math.min(office instanceof OfficePreview.Deck?900:720,visual.getWidth()-40));d.getDialogPane().setPrefHeight(Math.min(office instanceof OfficePreview.Word?800:650,visual.getHeight()-60));var officeView=new OfficeRenderView(path,OfficePreviewView.create(office));d.getDialogPane().setContent(officeView);d.addEventHandler(DialogEvent.DIALOG_HIDDEN,e->officeView.close());d.addEventHandler(DialogEvent.DIALOG_SHOWN,event->{if(d.getDialogPane().getScene().getWindow() instanceof Stage w){w.setMaxHeight(visual.getHeight());w.setMaxWidth(visual.getWidth());if(w.getHeight()>visual.getHeight()-20)w.setHeight(visual.getHeight()-20);if(w.getY()+w.getHeight()>visual.getMaxY())w.setY(Math.max(visual.getMinY(),visual.getMaxY()-w.getHeight()));}}); }else if(value instanceof PdfPreview.Page pdf){var view=new PagedPreviewView(path,pdf,pdfPassword);d.getDialogPane().setPrefSize(940,680);d.getDialogPane().setContent(view);d.addEventHandler(DialogEvent.DIALOG_HIDDEN,e->view.close());}else if(value instanceof MediaSource media){try{var view=new MediaPreviewView(media.path());d.getDialogPane().setPrefSize(view.getPrefWidth(),view.getPrefHeight());d.getDialogPane().setContent(view);d.addEventHandler(DialogEvent.DIALOG_HIDDEN,e->view.close());}catch(RuntimeException ex){d.getDialogPane().setContent(label("Формат или кодек не поддерживается: "+Objects.toString(ex.getMessage(),""),"muted"));}}else if(value instanceof ImagePreviewData data){var img=new javafx.scene.image.Image(new ByteArrayInputStream(data.bytes()),0,0,true,true);if(img.isError()){d.getDialogPane().setContent(label("Не удалось прочитать изображение","muted"));}else{d.getDialogPane().setPrefSize(800,620);var gallery=lastEntries.stream().map(FileEntry::path).filter(p->Objects.equals(p.getParent(),path.getParent())&&Set.of(".png",".jpg",".jpeg",".gif",".bmp").contains(extension(p).toLowerCase(Locale.ROOT))).toList();int index=gallery.indexOf(path);Runnable prev=index>0?()->{Path target=gallery.get(index-1);d.close();selectPath(target);previewPath(target);}:null;Runnable next=index>=0&&index+1<gallery.size()?()->{Path target=gallery.get(index+1);d.close();selectPath(target);previewPath(target);}:null;d.getDialogPane().setContent(new ImagePreviewView(img,prev,next,index>=0?(index+1)+" / "+gallery.size():""));}}else if(value instanceof SvgPreview.Data svg){d.getDialogPane().setContent(new SvgPreviewView(svg));}else if(value instanceof ArchivePreview.Data archive){var archiveView=new ArchivePreviewView(ws.root,path,archive,names->{if(busy)return;d.close();work("Распаковка…",()->{Path dst=ArchivePreview.unpack(ws.root,checked(ws,path),names);operations.created(dst);return dst;},dst->{status.setText("Распаковано: "+dst.getFileName());scan();scanSecond();});});d.getDialogPane().setContent(archiveView);d.addEventHandler(DialogEvent.DIALOG_HIDDEN,e->archiveView.close());}else if(value instanceof TextPreviewView.Data data){d.getDialogPane().setContent(new TextPreviewView(data));}else if(ext.equals(".md")){ScrollPane md=new ScrollPane(MarkdownPreview.render((String)value));md.setFitToWidth(true);md.setPrefViewportHeight(440);d.getDialogPane().setContent(md);}else{TextArea area=new TextArea((String)value);area.setEditable(false);area.setWrapText(true);area.setPrefRowCount(16);area.getStyleClass().add("document-preview");VBox box=new VBox(8,label(text?"UTF-8 (первые 64 КиБ)":"Ограниченный предпросмотр содержимого","muted"),area,localizedButton("Копировать текст","copy",()->{ClipboardContent c=new ClipboardContent();String valueText=area.getSelectedText().isEmpty()?area.getText():area.getSelectedText();c.putString(valueText);Clipboard.getSystemClipboard().setContent(c);clipboardHistory.addText(valueText);}));VBox.setVgrow(area,Priority.ALWAYS);d.getDialogPane().setContent(box);}d.getDialogPane().addEventFilter(KeyEvent.KEY_PRESSED,e->{if(e.getCode()==KeyCode.SPACE&&!(d.getDialogPane().getContent() instanceof MediaPreviewView)&&!(d.getDialogPane().getContent() instanceof ArchivePreviewView)&&!(d.getDialogPane().getScene().getFocusOwner() instanceof TextInputControl)){d.close();e.consume();return;}if(e.getCode()!=KeyCode.ESCAPE&&(d.getDialogPane().getContent() instanceof PagedPreviewView||d.getDialogPane().getContent() instanceof ImagePreviewView||d.getDialogPane().getContent() instanceof MediaPreviewView||d.getDialogPane().getContent() instanceof OfficeRenderView||d.getDialogPane().getContent() instanceof TextPreviewView||d.getDialogPane().getContent() instanceof ArchivePreviewView||d.getDialogPane().getContent() instanceof SvgPreviewView))return;if(value instanceof OfficePreview.Deck&&(e.getCode()==KeyCode.LEFT||e.getCode()==KeyCode.RIGHT||e.getCode()==KeyCode.PAGE_UP||e.getCode()==KeyCode.PAGE_DOWN)){String id=(e.getCode()==KeyCode.LEFT||e.getCode()==KeyCode.PAGE_UP)?"#office-slide-prev":"#office-slide-next";if(d.getDialogPane().lookup(id) instanceof Button b)b.fire();e.consume();return;}if(e.getCode()!=KeyCode.ESCAPE&&(e.isShortcutDown()||(d.getDialogPane().getScene().getFocusOwner() instanceof TextInputControl||d.getDialogPane().getScene().getFocusOwner()!=null&&"markdown-selectable".equals(d.getDialogPane().getScene().getFocusOwner().getId()))))return;if(e.getCode()==KeyCode.SPACE||e.getCode()==KeyCode.ESCAPE){d.close();e.consume();}else if(e.getCode()==KeyCode.ENTER){d.close();external(path);e.consume();}else if(e.getCode()==KeyCode.LEFT||e.getCode()==KeyCode.RIGHT){int i=lastEntries.stream().map(FileEntry::path).toList().indexOf(path)+(e.getCode()==KeyCode.RIGHT?1:-1);if(i>=0&&i<lastEntries.size()){Path next=lastEntries.get(i).path();d.close();selectPath(next);previewFile();}e.consume();}});d.addEventHandler(DialogEvent.DIALOG_SHOWN,e->{if(d.getDialogPane().getScene().getWindow() instanceof Stage w){var visual=Screen.getScreensForRectangle(stage.getX(),stage.getY(),Math.max(1,stage.getWidth()),Math.max(1,stage.getHeight())).stream().findFirst().orElse(Screen.getPrimary()).getVisualBounds();w.setMaxWidth(visual.getWidth());w.setMaxHeight(visual.getHeight());w.setWidth(Math.min(w.getWidth(),visual.getWidth()-16));w.setHeight(Math.min(w.getHeight(),visual.getHeight()-16));w.setX(Math.max(visual.getMinX(),Math.min(w.getX(),visual.getMaxX()-w.getWidth())));w.setY(Math.max(visual.getMinY(),Math.min(w.getY(),visual.getMaxY()-w.getHeight())));}});pane.applyCss();pane.layout();if(pane.getScene().getWindow() instanceof Stage window&&!window.isMaximized()){window.sizeToScene();if(window.getWidth()>Screen.getPrimary().getVisualBounds().getWidth())window.setMaximized(true);}};
        d.show();pending.set(Thread.ofVirtual().start(()->{try{Object result=job.call();long prepared=System.nanoTime();Platform.runLater(()->{pending.set(null);if(d.isShowing()&&quickDialog==d){try{render.accept(result);if(!attachment&&store==ws)remember(path);
            if(result instanceof PdfPreview.Page||result instanceof OfficePreview.Document){
                // Record only after actual successful content installation and CSS/layout; cancelled or replaced previews are not samples.
                Platform.runLater(()->{if(d.isShowing()&&quickDialog==d&&pane.getContent()!=placeholder){
                    pane.applyCss();pane.layout();PerformanceMetrics.document(measuredMode,ext,measuredStart,prepared,System.nanoTime());
                }});
            }else if(!(result instanceof PdfPreview.PasswordRequired)&&!(result instanceof String))PerformanceMetrics.preview(measuredMode,ext,measuredStart);}catch(RuntimeException ex){pane.setContent(new Label("Ошибка предпросмотра: "+Objects.toString(ex.getMessage(),"")));}}});}catch(Exception ex){if(!Thread.currentThread().isInterrupted())Platform.runLater(()->{if(d.isShowing())pane.setContent(new Label("Не удалось открыть: "+Objects.toString(ex.getMessage(),"")));});}}));
    }
    private List<Path> chosen(){return tileMode?List.copyOf(tileSelection):files.getSelectionModel().getSelectedItems().stream().map(FileEntry::path).toList();}
    private void go(Path p){if(selectedDrive!=null)showDrive(null);if(store==null||p==null)return;try{p=p.toAbsolutePath().normalize();if(!p.startsWith(store.root)||p.startsWith(store.root.resolve(".journal"))||!Files.isDirectory(p,LinkOption.NOFOLLOW_LINKS)||!p.toRealPath().startsWith(store.root.toRealPath()))return;if(!p.equals(current)){slideDirection=current.startsWith(p)?-1:1;back.push(current);forward.clear();current=p;sound(NotificationSounds.Event.FOLDER_OPEN);clearFiles();saveTabs();updateTabBar();scan();}}catch(IOException e){error(e);}}
    private void history(Deque<Path> from,Deque<Path> to){if(!from.isEmpty()){Path p=from.pop();if(!Files.isDirectory(p,LinkOption.NOFOLLOW_LINKS))return;slideDirection=from==back?-1:1;to.push(current);current=p;sound(NotificationSounds.Event.FOLDER_OPEN);clearFiles();saveTabs();updateTabBar();scan();}}
    private void clearFiles(){finishMarquee();animations.reset(fileView);tileScroll.setVvalue(0);animateDirectory=true;pendingRename=null;commitInline=null;inlineInput=null;renameAfterScan=null;tabRestoreSelection=List.of();selectionAnchor=null;tileSelection.clear();files.getSelectionModel().clearSelection();renderFiles(List.of());address.setText(current.toString());updateBreadcrumbs();}
    private boolean protectedFolder(Path p){return FileOperations.protectedPath(store.root,p);}
    private boolean generatedFolder(Path p){return all.stream().anyMatch(h->{Path subject=WorkspaceRules.subject(store.root.toFile(),h.subject()).toPath();return p.equals(subject)||p.equals(subject.resolve("Мои работы"))||p.equals(subject.resolve("Материалы преподавателя"));});}
    private void refreshClipboard(){for(Node n:tiles.getChildren())n.pseudoClassStateChanged(CUT,cut&&clipboard.contains(n.getUserData()));files.refresh();}
    private static Path checked(WorkspaceStore ws,Path p)throws IOException{Path n=p.toAbsolutePath().normalize();if(!n.startsWith(ws.root)||Files.isSymbolicLink(n)||!n.toRealPath().startsWith(ws.root.toRealPath()))throw new IOException("Путь вне рабочей среды");return n;}
    private void create(boolean folder){if(busy||current==null)return;ask(folder?"Новая папка":"Новый файл",folder?"Новая папка":"main.py").ifPresent(name->createAt(folder,name,null));}
    private void createBoundFolder(){if(busy||current==null)return;Homework h=chooseTask();if(h!=null)ask("Папка по заданию",assignmentName(h,"")).ifPresent(n->createAt(true,n,h));}
    private Homework chooseTask(){if(all.isEmpty())return null;Dialog<Homework> d=new Dialog<>();styleDialog(d);d.setTitle(UiLanguage.text("Выберите задание"));ComboBox<Homework> choice=new ComboBox<>();choice.getItems().setAll(all);choice.setConverter(new javafx.util.StringConverter<>(){public String toString(Homework h){return h==null?"":h.subject()+" / "+h.title()+" ("+taskDate(h.due(),"без срока")+", "+h.status().label()+")";}public Homework fromString(String value){return null;}});choice.setMaxWidth(Double.MAX_VALUE);choice.getSelectionModel().selectFirst();d.getDialogPane().setContent(choice);d.getDialogPane().getButtonTypes().addAll(ButtonType.OK,ButtonType.CANCEL);d.setResultConverter(b->b==ButtonType.OK?choice.getValue():null);return d.showAndWait().orElse(null);}
    private void createAt(boolean folder,String name,Homework h){var ws=store;Path dir=current;work("Создание…",()->{Path p=Disk.unique(checked(ws,dir),WorkspaceRules.safeName(name));if(folder)Files.createDirectory(p);else Files.createFile(p);if(h!=null)ws.bind(p,h);operations.created(p);return p;},p->{sound(NotificationSounds.Event.FILE_CREATED);if(h!=null){scan();}else createdFile(p);});}
    private void renameFile(boolean byTask){if(busy||chosen().size()!=1)return;Path from=chosen().getFirst();if(protectedFolder(from)){UiLanguage.display(status,"Служебные папки защищены");return;}if(generatedFolder(from)&&!confirm("Переименование","Стандартная учебная папка может быть создана заново при синхронизации. Продолжить?"))return;if(!byTask){beginInlineRename(from);return;}Homework h=chooseTask();if(h==null)return;String def=assignmentName(h,Files.isDirectory(from)?"":extension(from));beginInlineRename(from,def,h);}
    private static String extension(Path p){String n=p.getFileName().toString();int i=n.lastIndexOf('.');return i>0?n.substring(i):"";}
    static void bindSubmissionRequirements(Node send,Label hint,ListView<Path> files,TextArea answer,
            TextField hours,TextField minutes,javafx.beans.property.IntegerProperty rating){
        var missing=javafx.beans.binding.Bindings.createStringBinding(()->{
            List<String> problems=new ArrayList<>();
            if(files.getItems().isEmpty()&&answer.getText().isBlank())problems.add("добавьте файл или заполните «Текстовый ответ»");
            try{ru.javajournal.core.service.WorkSubmission.parseDuration(hours.getText(),minutes.getText());}
            catch(IllegalArgumentException ex){problems.add(ex.getMessage());}
            if(rating.get()<1||rating.get()>5)problems.add("выберите от 1 до 5 звёзд");
            if(problems.isEmpty())return "";
            String message=String.join(". ",problems.stream().map(t->Character.toUpperCase(t.charAt(0))+t.substring(1)).toList());
            return message+".";
        },files.getItems(),answer.textProperty(),hours.textProperty(),minutes.textProperty(),rating);
        hint.textProperty().bind(missing);
        hint.visibleProperty().bind(missing.isNotEmpty());hint.managedProperty().bind(hint.visibleProperty());
        send.disableProperty().bind(missing.isNotEmpty());
    }

    static void timeField(TextField field,String initial,String id){
        field.setId(id);field.setAlignment(Pos.CENTER);field.setPrefColumnCount(3);
        field.setTextFormatter(new TextFormatter<String>(change->change.getControlNewText().matches("[0-9]{0,2}")?change:null));
        Runnable pad=()->{String value=field.getText();if(value.length()==1)field.setText("0"+value);};
        field.setText(initial);pad.run();
        field.focusedProperty().addListener((o,old,focused)->{if(!focused)pad.run();else Platform.runLater(()->{if(field.isFocused()&&!field.isPressed())field.selectAll();});});
        field.setOnAction(e->{pad.run();field.selectAll();});
    }
    private void importFiles(){if(current==null||busy)return;var selected=chooseFiles(current);if(!selected.isEmpty())copyInputs(selected);}

    private void importFolder(){if(current==null||busy)return;DirectoryChooser c=new DirectoryChooser();UiLanguage.title(c,"Импорт папки");File f=pickDirectory(c);if(f!=null)copyInputs(List.of(f.toPath()));}
    private void copyInputs(List<Path> inputs){if(current==null||busy)return;var ws=store;Path dir=current;work("Копирование…",()->{checked(ws,dir);for(Path p:inputs){Path dst=Disk.unique(dir,WorkspaceRules.safeName(p.getFileName().toString()));Disk.copy(p,dst);operations.created(dst);}return null;},v->scan());}
    private void archive(){
        if(busy||chosen().isEmpty())return;List<Path> items=List.copyOf(chosen());var ws=store;Path dir=current;
        Dialog<ButtonType> d=new Dialog<>();styleDialog(d);d.setTitle("Создать архив");
        CheckBox forTask=new CheckBox("Архив для сдачи задания");ComboBox<Homework> task=new ComboBox<>();task.getItems().setAll(all);task.setConverter(new javafx.util.StringConverter<>(){public String toString(Homework h){return h==null?"":h.subject()+" / "+h.title();}public Homework fromString(String value){return null;}});task.setMaxWidth(Double.MAX_VALUE);task.disableProperty().bind(forTask.selectedProperty().not());forTask.setDisable(all.isEmpty());
        var matches=all.stream().filter(h->items.stream().allMatch(p->ws.boundPathsForDisplay(h.id()).stream().anyMatch(bound->p.equals(bound)||p.startsWith(bound)))).toList();if(matches.size()==1){task.setValue(matches.getFirst());forTask.setSelected(true);}
        TextField name=new TextField(items.size()==1?WorkspaceRules.safeName(items.getFirst().getFileName().toString())+".zip":"Архив.zip");CheckBox open=new CheckBox("Открыть форму сдачи после создания");open.disableProperty().bind(forTask.selectedProperty().not());Runnable suggest=()->{if(forTask.isSelected()&&task.getValue()!=null)name.setText(assignmentName(task.getValue(),".zip"));};task.valueProperty().addListener((o,a,b)->suggest.run());forTask.selectedProperty().addListener((o,a,b)->suggest.run());suggest.run();
        VBox picked=new VBox(5);Map<Path,CheckBox> selections=new LinkedHashMap<>();for(Path p:items){CheckBox check=new CheckBox(p.getFileName().toString());check.setSelected(true);selections.put(p,check);picked.getChildren().add(check);}ScrollPane scroll=new ScrollPane(picked);scroll.setFitToWidth(true);scroll.setPrefViewportHeight(150);
        Label info=label("В режиме сдачи исключаются известные служебные каталоги и файлы с секретами. Исходные файлы сохраняются.","muted");info.setWrapText(true);d.getDialogPane().setContent(new VBox(10,forTask,task,new Label("Имя архива"),name,new Label("Выбранные объекты"),scroll,info,open));d.getDialogPane().getButtonTypes().addAll(ButtonType.OK,ButtonType.CANCEL);
        if(d.showAndWait().orElse(ButtonType.CANCEL)!=ButtonType.OK)return;Homework h=forTask.isSelected()?task.getValue():null;if(forTask.isSelected()&&h==null){showNotice("Выберите задание");return;}var selected=selections.entrySet().stream().filter(e->e.getValue().isSelected()).map(Map.Entry::getKey).toList();String filename=name.getText().strip();if(!filename.toLowerCase(Locale.ROOT).endsWith(".zip"))filename+=".zip";String target=filename;
        work("Архивация…",()->{Path p=SafeArchive.pack(ws.root,dir,selected,target,h!=null);if(h!=null)ws.bind(p,h);operations.created(p);return p;},p->{status.setText(UiLanguage.text("Создан ")+p.getFileName());sound(NotificationSounds.Event.ARCHIVE);scan();if(h!=null&&open.isSelected())submitHomework(h);});
    }
    private void clip(boolean move){if(busy)return;List<Path> p=chosen();if(p.isEmpty()){UiLanguage.display(status,"Выберите файл или папку");return;}if(move&&p.stream().anyMatch(this::protectedFolder)){UiLanguage.display(status,"Служебную папку нельзя переместить");return;}clipboard=List.copyOf(p);cut=move;clipboardHistory.addFiles(clipboard,cut);SystemClipboard.publish(clipboard);for(FxWorkspace w:windows)if(w!=this&&w.store==store){w.clipboard=clipboard;w.cut=cut;w.refreshClipboard();}refreshClipboard();status.setText((move?"Вырезано: ":"Скопировано: ")+p.size()+". Ctrl+V в папке назначения");}
    private void paste(){if(busy||current==null)return;var system=SystemClipboard.read();if(system.files().isEmpty()){UiLanguage.display(status,"Буфер файлов пуст");return;}if(!system.internal()||!system.files().equals(clipboard)){clipboard=system.files();cut=false;}var ws=store;Path dir=current;List<Path> items=clipboard;boolean move=cut&&system.internal();if(!system.internal()||items.stream().anyMatch(p->!p.startsWith(ws.root))){copyInputs(items);return;}if(move&&items.stream().anyMatch(this::generatedFolder)&&!confirm("Перемещение","Стандартные учебные папки могут быть созданы снова при загрузке или синхронизации. Переместить выбранные элементы?"))return;
        transferBatch(ws,dir,items,move,r->{if(move){clipboard=r.failed();cut=!clipboard.isEmpty();if(SystemClipboard.read().equals(system))SystemClipboard.publish(clipboard);for(FxWorkspace w:windows)if(w!=this&&w.store==store){w.clipboard=clipboard;w.cut=cut;w.refreshClipboard();}}refreshClipboard();scan();if(!r.errors().isEmpty())error(new IOException(r.message()));else {status.setText(r.message());sound(move?NotificationSounds.Event.MOVE:NotificationSounds.Event.COPY);}});}
    private void trash(){if(busy)return;List<Path> items=chosen();if(items.isEmpty()){UiLanguage.display(status,"Выберите файл или папку");return;}if(items.stream().anyMatch(this::protectedFolder)){error(new IOException("Служебную папку нельзя удалить"));return;}if(!java.awt.Desktop.isDesktopSupported()||!java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.MOVE_TO_TRASH)){error(new IOException("Системная корзина недоступна на этой платформе. Файлы не удалены."));return;}String warning=items.stream().anyMatch(this::generatedFolder)?"\nСтандартные учебные папки могут быть созданы снова при синхронизации.":"";if(!confirm("Корзина","Переместить выбранные элементы ("+items.size()+") в системную корзину?"+warning))return;var ws=store;work("Перемещение в корзину…",()->FileOperations.trash(ws,items,p->java.awt.Desktop.getDesktop().moveToTrash(p.toFile())),r->{clipboard=clipboard.stream().filter(p->!r.completed().contains(p)).toList();if(clipboard.isEmpty())cut=false;refreshClipboard();scan();if(!r.errors().isEmpty())error(new IOException(r.message()));else {status.setText(r.message());sound(NotificationSounds.Event.DELETE);}});}
    private void open(){if(!chosen().isEmpty())openPath(chosen().getFirst());}
    private void openPath(Path p){if(Files.isDirectory(p,LinkOption.NOFOLLOW_LINKS))go(p);else if(EditorFiles.editable(p)&&!Set.of("txt","csv").contains(EditorFiles.extension(p)))edit(p);else external(p);}
    private void external(Path p){if(p==null||store==null)return;var ws=store;work("Открытие…",()->{java.awt.Desktop.getDesktop().open(checked(ws,p).toFile());return null;},v->{if(store==ws)remember(p);});}
    private void edit(Path p){if(store==null)return;var ws=store;work("Открытие редактора…",()->EditorFiles.read(ws.root,p),snapshot->{if(store!=ws)return;if(Set.of("txt","md").contains(EditorFiles.extension(p))){new PlainEditor(stage,theme,ws.root,p,snapshot);remember(p);return;}if(editor==null||!editor.isOpen()){
            editor=new FxEditor(stage,theme);
            editor.onOpened((base,file)->{if(store!=null&&store.root.equals(base))remember(file);});
        }editor.setBackgroundAppearance(backgroundAppearance);editor.setMotion(motion.isSelected(),motionSpeed);editor.open(ws.root,p,snapshot);});}
    private void chooseRoot(){if(busy||store==null)return;DirectoryChooser c=new DirectoryChooser();UiLanguage.title(c,"Корневая папка");File f=pickDirectory(c);if(f==null)return;var src=source;var list=List.copyOf(all);Path p=src==null?f.toPath():f.toPath().resolve(store.root.getFileName());work("Подготовка папки…",()->{WorkspaceStore ws=new WorkspaceStore(p);prepare(ws,list);return new Session(ws,src,list);},s->{prefs.put(src==null?"demoRoot":"liveRoot",f.getAbsolutePath());install(s);clearFiles();scan();});}
    private final ThemeRepository themeRepository=new ThemeRepository(prefs);
    private final Map<String,Theme> themeChoices=new LinkedHashMap<>();
    private boolean updatingPresets;
    private void refreshPresets(ComboBox<String> presets){
        updatingPresets=true;
        try{themeChoices.clear();for(Theme t:BuiltInThemes.ALL)themeChoices.put(t.name(),t);
            themeRepository.all().forEach((n,t)->themeChoices.put("Моя: "+n,t));
            presets.getItems().setAll(themeChoices.keySet());presets.getItems().add("Пользовательская");
            presets.setValue(themeChoices.entrySet().stream().filter(e->e.getValue().equals(theme)).map(Map.Entry::getKey).findFirst().orElse("Пользовательская"));
        }finally{updatingPresets=false;}
    }
    private ListCell<String> themeCell(){return new ListCell<>(){
        @Override protected void updateItem(String item,boolean empty){super.updateItem(item,empty);setText(null);setGraphic(null);if(empty||item==null)return;Theme t=themeChoices.getOrDefault(item,theme);HBox sample=new HBox(2);for(String c:List.of(t.background(),t.surface(),t.accent())){Region swatch=new Region();swatch.setMinSize(11,14);swatch.setStyle("-fx-background-color:"+c+";-fx-background-radius:2;");sample.getChildren().add(swatch);}setText(item);setGraphic(sample);}
    };}
    private Node iconSettings(){ComboBox<Icons.Pack> packs=new ComboBox<>();packs.setId("icon-pack");packs.getItems().setAll(Icons.Pack.values());packs.setValue(Icons.packProperty().get());packs.valueProperty().bindBidirectional(Icons.packProperty());sizeControl(packs);packs.setPrefWidth(200);ComboBox<String> weights=new ComboBox<>();weights.setId("icon-weight");weights.getItems().setAll(Icons.WEIGHTS);weights.setValue(Icons.weightProperty().get());weights.valueProperty().bindBidirectional(Icons.weightProperty());weights.disableProperty().bind(Icons.packProperty().isNotEqualTo(Icons.Pack.PHOSPHOR));sizeControl(weights);packs.setOnAction(e->{if(packs.getValue()!=null)prefs.put("iconPack",packs.getValue().name());});weights.setOnAction(e->{if(weights.getValue()!=null)prefs.put("iconWeight",weights.getValue());});HBox sample=row(Icons.icon("folder",26),Icons.icon("file-text",26),Icons.icon("search",26),Icons.icon("settings",26),Icons.icon("trash-2",26),Icons.icon("download",26));return new VBox(8,localizedLabel("Набор значков","section-title"),row(packs,weights),sample,localizedLabel("Стиль значков не зависит от цветовой темы.","muted"));}
    private Node motionSettings(){Slider speed=new Slider(.5,2,motionSpeed);speed.setId("motion-speed");speed.setBlockIncrement(.25);speed.setMajorTickUnit(.5);speed.setShowTickLabels(true);speed.disableProperty().bind(motion.selectedProperty().not());Label value=label(String.format(Locale.ROOT,"%.2f×",motionSpeed),"muted");speed.valueProperty().addListener((o,a,b)->{motionSpeed=b.doubleValue();prefs.putDouble("motionSpeed",motionSpeed);value.setText(String.format(Locale.ROOT,"%.2f×",motionSpeed));animations.configure(motion.isSelected(),motionSpeed);decorate(root,theme);if(editor!=null)editor.setMotion(motion.isSelected(),motionSpeed);});return row(localizedLabel("Скорость анимаций",null),speed,value);}
    private WorkspaceArchive archiveEngine(){return new WorkspaceArchive(prefs,Path.of(System.getProperty("user.home")));}
    private void automationSettings(){if(store==null||busy)return;try{new AutomationAppearance(store.root,this::styleDialog).show();}catch(Exception e){error(e);}}
    private String backupKey(){return "backup.auto."+Disk.key(store.root.toString()).substring(0,16);}
    private void namedProfiles(){if(busy)return;try{AppearanceProfiles profiles=new AppearanceProfiles(Path.of(System.getProperty("user.home")),archiveEngine());Dialog<ButtonType> d=new Dialog<>();styleDialog(d);UiLanguage.title(d,"Профили оформления");ListView<String> list=new ListView<>(FXCollections.observableArrayList(profiles.list()));list.getStyleClass().add("zebra-list");list.setPrefHeight(210);Label description=new Label("Профили сохраняют тему, фотофоны, значки, звуки, язык и настройки интерфейса. Пароли и токены не входят в профиль.");description.setWrapText(true);Button save=localizedButton("Сохранить текущий",null,()->{TextInputDialog name=new TextInputDialog();styleDialog(name);UiLanguage.title(name,"Имя профиля");name.setHeaderText(null);name.showAndWait().ifPresent(n->{d.close();work("Сохранение профиля…",()->{profiles.save(n);return null;},v->status.setText("Профиль сохранён"));});});Button apply=localizedButton("Применить",null,()->{String n=list.getSelectionModel().getSelectedItem();if(n!=null&&confirm("Применить профиль","Заменить оформление? Для полного применения перезапустите Орбиту.")){d.close();work("Применение профиля…",()->{profiles.apply(n);return null;},v->status.setText("Профиль применён. Перезапустите PW"));}});Button export=localizedButton("Экспорт",null,()->{String n=list.getSelectionModel().getSelectedItem();if(n==null)return;FileChooser chooser=archiveChooser();chooser.setInitialFileName(n+".zip");File f=chooser.showSaveDialog(d.getDialogPane().getScene().getWindow());if(f!=null){d.close();work("Экспорт профиля…",()->{profiles.export(n,f.toPath());return null;},v->status.setText("Профиль экспортирован"));}});Button remove=localizedButton("Удалить",null,()->{String n=list.getSelectionModel().getSelectedItem();if(n!=null&&confirm("Удалить профиль","Удалить сохранённый профиль «"+n+"»? Текущее оформление не изменится.")){try{profiles.delete(n);list.getItems().setAll(profiles.list());}catch(Exception e){error(e);}}});for(Button b:List.of(apply,export,remove))b.disableProperty().bind(list.getSelectionModel().selectedItemProperty().isNull());d.getDialogPane().setContent(new VBox(10,description,list,new FlowPane(8,8,save,apply,export,remove)));d.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);d.showAndWait();}catch(Exception e){error(e);}}
    private void archiveSettings(){if(store==null||busy)return;Dialog<ButtonType> d=new Dialog<>();styleDialog(d);UiLanguage.title(d,"Резервирование и профили");CheckBox documents=UiLanguage.localized(new CheckBox(),"Включить пользовательские файлы (до 512 МиБ)");Label automatic=new Label(prefs.get(backupKey(),"Автоматическое резервирование выключено"));automatic.setWrapText(true);Label hint=new Label("Профили оформления включают тему, значки, язык, меню, фотографии и звуки. Копии рабочей среды содержат сохранённые заметки, календарь, индекс, шаблоны и правила. Пароли и токены не экспортируются. Восстановление файлов выполняется только в новый каталог.");hint.setWrapText(true);
        Button saveAppearance=localizedButton("Экспорт профиля оформления",null,()->{d.close();exportArchive(false,false);});Button loadAppearance=localizedButton("Импорт профиля оформления",null,()->{d.close();importAppearance();});Button backup=localizedButton("Создать резервную копию",null,()->{boolean include=documents.isSelected();d.close();exportArchive(true,include);});Button restore=localizedButton("Восстановить в новую папку",null,()->{d.close();restoreArchive();});Button verify=localizedButton("Проверить архив",null,()->{d.close();File f=pickFile(archiveChooser(),false);if(f!=null)work("Проверка архива…",()->archiveEngine().verify(f.toPath()),kind->status.setText(kind?"Резервная копия цела":"Профиль оформления цел"));});Button auto=localizedButton("Настроить ежедневное резервирование",null,()->{DirectoryChooser c=new DirectoryChooser();File f=c.showDialog(d.getDialogPane().getScene().getWindow());if(f==null)return;Path target=f.toPath().toAbsolutePath().normalize();if(target.startsWith(store.root)){automatic.setText("Выберите каталог вне рабочей среды");return;}prefs.put(backupKey(),target.toString());automatic.setText(target.toString());scheduleBackup();});Button disable=localizedButton("Отключить",null,()->{prefs.remove(backupKey());automatic.setText("Автоматическое резервирование выключено");});d.getDialogPane().setContent(new VBox(10,hint,localizedButton("Именованные профили",null,()->{d.close();namedProfiles();}),saveAppearance,loadAppearance,new Separator(),documents,backup,restore,verify,new Separator(),automatic,new FlowPane(8,8,auto,disable)));d.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);d.showAndWait();}
    private List<Path> chooseFiles(Path initial){
        return OrbitaFiles.request(OrbitaFiles.Mode.MULTIPLE,initial,store.root,this::styleDialog,"Выбор файлов","",List.of(),
            recentPaths(),p->previewPath(p,"",true));
    }
    private List<Path> recentPaths(){
        if(store==null)return List.of();
        return store.recentFiles();
    }
    private File pickFile(FileChooser chooser,boolean save){
        Path home=store==null?Path.of(System.getProperty("user.home")):store.root;
        Path initial=chooser.getInitialDirectory()==null?(current==null?home:current):chooser.getInitialDirectory().toPath();
        var types=chooser.getExtensionFilters().stream().flatMap(f->f.getExtensions().stream()).toList();
        return OrbitaFiles.request(save?OrbitaFiles.Mode.SAVE:OrbitaFiles.Mode.OPEN,initial,home,this::styleDialog,
                chooser.getTitle(),chooser.getInitialFileName(),types,save?List.of():recentPaths(),null).stream().findFirst().map(Path::toFile).orElse(null);
    }
    private File pickDirectory(DirectoryChooser chooser){
        Path home=store==null?Path.of(System.getProperty("user.home")):store.root;
        Path initial=chooser.getInitialDirectory()==null?home:chooser.getInitialDirectory().toPath();
        return OrbitaFiles.request(OrbitaFiles.Mode.DIRECTORY,initial,home,this::styleDialog,chooser.getTitle(),"",List.of(),List.of(),null)
                .stream().findFirst().map(Path::toFile).orElse(null);
    }
    private FileChooser archiveChooser(){FileChooser c=new FileChooser();c.getExtensionFilters().add(new FileChooser.ExtensionFilter("Архив Орбиты","*.orbitazip","*.OrbitaZIP","*.zip","*.pwzip","*.pvzip","*.PWZIP","*.PVZIP"));return c;}
    private void exportArchive(boolean backup,boolean documents){if(busy||store==null)return;if(academic!=null)academic.flush();FileChooser c=archiveChooser();c.setInitialFileName((backup?"Orbita-backup-":"Orbita-profile-")+LocalDate.now()+".OrbitaZIP");File f=pickFile(c,true);if(f==null)return;Path root=backup?store.root:null;work("Создание архива…",()->{archiveEngine().create(f.toPath(),root,documents);return null;},v->{status.setText("Архив сохранён: "+f.getName());sound(backup?NotificationSounds.Event.BACKUP_COMPLETE:NotificationSounds.Event.SETTINGS_SAVED);});}
    private void importAppearance(){File f=pickFile(archiveChooser(),false);if(f==null||!confirm("Импорт профиля","Настройки оформления будут заменены; для их полного применения перезапустите Орбиту. Продолжить?"))return;work("Импорт профиля…",()->{archiveEngine().applyAppearance(f.toPath());return null;},v->{status.setText("Профиль импортирован. Перезапустите Орбиту для применения оформления");sound(NotificationSounds.Event.SETTINGS_SAVED);});}
    private void restoreArchive(){File f=pickFile(archiveChooser(),false);if(f==null)return;Dialog<ButtonType> selection=new Dialog<>();styleDialog(selection);UiLanguage.title(selection,"Что восстановить");CheckBox metadata=new CheckBox("Заметки, календарь и служебные данные"),documents=new CheckBox("Пользовательские файлы");metadata.setSelected(true);documents.setSelected(true);selection.getDialogPane().setContent(new VBox(10,metadata,documents,new Label("Исходная рабочая папка не изменяется.")));selection.getDialogPane().getButtonTypes().addAll(ButtonType.OK,ButtonType.CANCEL);if(selection.showAndWait().orElse(ButtonType.CANCEL)!=ButtonType.OK||!metadata.isSelected()&&!documents.isSelected())return;DirectoryChooser chooser=new DirectoryChooser();chooser.setTitle("Каталог для новой восстановленной папки");File parent=pickDirectory(chooser);if(parent==null)return;Path target=parent.toPath().resolve("Orbita-restored-"+java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")));boolean includeMetadata=metadata.isSelected(),includeDocuments=documents.isSelected();work("Восстановление…",()->{archiveEngine().restoreWorkspace(f.toPath(),target,includeMetadata,includeDocuments);return target;},path->{status.setText("Восстановлено в "+path);sound(NotificationSounds.Event.RESTORE_COMPLETE);});}
    private void scheduleBackup(){if(extraWindow||store==null)return;if(backupTimer==null){backupTimer=new Timeline(new KeyFrame(Duration.minutes(5),e->{automaticBackup();automaticCloudBackup();}));backupTimer.setCycleCount(Animation.INDEFINITE);backupTimer.play();}automaticBackup();}
    private void automaticBackup(){if(closed||busy||store==null||DownloadCenter.INSTANCE.hasActive())return;String value=prefs.get(backupKey(),"");if(value.isBlank())return;Path workspace=store.root,dir;try{dir=Path.of(value).toAbsolutePath().normalize();if(dir.startsWith(workspace))return;}catch(RuntimeException e){return;}Path target=dir.resolve("PW-"+Disk.key(workspace.toString()).substring(0,10)+"-"+LocalDate.now()+".zip");if(academic!=null&&!academic.readyForBackup())return;if(!BACKUPS.add(target))return;var archive=archiveEngine();Thread.ofVirtual().name("orbita-local-backup").start(()->{try{if(!Files.isDirectory(dir)||Files.exists(target))return;archive.create(target,workspace,false);Platform.runLater(()->{if(!closed){status.setText("Ежедневная копия сохранена");sound(NotificationSounds.Event.BACKUP_COMPLETE);}});}catch(Exception e){Platform.runLater(()->{if(!closed)status.setText("Ошибка резервирования: "+e.getMessage());});}finally{BACKUPS.remove(target);}});}
    private Timeline updateCheckTimer;
    private Thread updateCheckThread;
    private long updateCheckGeneration;
    private boolean updateResultRequested;
    private String lastUpdateCandidate="";
    private void stopUpdateCheck(){
        updateCheckGeneration++;
        updateResultRequested=false;
        if(updateCheckTimer!=null){updateCheckTimer.stop();updateCheckTimer=null;}
        if(updateCheckThread!=null){updateCheckThread.interrupt();updateCheckThread=null;}
    }
    static final String UPDATE_REPO="PaCcBeTu3aKaT/Orbita";
    private void scheduleUpdateCheck(){
        stopUpdateCheck();
        if(extraWindow||foreignComputer||closed||Boolean.getBoolean("jw.demo"))return;
        updateCheckTimer=new Timeline(new KeyFrame(Duration.hours(6),e->checkUpdateMetadata(false)));
        updateCheckTimer.setCycleCount(Timeline.INDEFINITE);updateCheckTimer.play();
        Platform.runLater(()->checkUpdateMetadata(false));
    }
    private void checkUpdateMetadata(boolean explicit){
        if(closed)return;
        if(extraWindow||foreignComputer||Boolean.getBoolean("jw.demo")){
            if(explicit)showNotice(extraWindow?"Проверьте обновления в основном окне Орбиты":
                foreignComputer?"На общественном компьютере проверка обновлений отключена":
                    "В демонстрационном режиме проверка обновлений отключена");
            return;
        }
        if(explicit){
            updateResultRequested=true;
            showNotice(updateCheckThread==null?"Проверяем обновления Орбиты…":"Проверка уже идёт. Результат появится здесь.");
        }
        if(updateCheckThread!=null)return;
        String repoName=UPDATE_REPO,channel=ReleaseUpdateCheck.channelFor(WorkspaceBrand.BUILD);
        if(repoName.isBlank())return;
        long generation=updateCheckGeneration;
        updateCheckThread=Thread.ofVirtual().start(()->{
            try(var client=new GitHubClient(java.net.URI.create("https://api.github.com"),"")){
                var result=ReleaseUpdateCheck.find(client.releases(GitHubClient.Repo.parse(repoName)),WorkspaceBrand.BUILD,channel,ReleasePackages.platform());
                String publisher=System.getProperty("orbita.updatePublisher","");
                boolean verified=false;
                if(result.isPresent()&&!publisher.isBlank()){
                    var key=ReleasePackages.publicKey(Path.of(publisher));
                    var packages=new ReleasePackages(packageRoot());
                    String expected=result.get().version();
                    verified=packages.hasVerifiedUpdate(expected,key,WorkspaceBrand.BUILD,channel);
                    if(!verified){
                        Path temp=Files.createTempDirectory("orbita-update-");
                        try{
                            Path bundle=client.asset(GitHubClient.Repo.parse(repoName),result.get().asset(),temp,temp);
                            if(Thread.currentThread().isInterrupted())return;
                            packages.stageUpdate(bundle,key,WorkspaceBrand.BUILD,channel,expected);
                            verified=true;
                        }finally{PreviewProcess.removeTree(temp);}
                    }
                }
                boolean ready=verified;
                Platform.runLater(()->{
                    if(closed||generation!=updateCheckGeneration)return;
                    boolean requested=finishUpdateCheck();
                    if(result.isPresent()){
                        String candidate=repoName+"/"+channel+"/"+result.get().version();
                        if(requested||!candidate.equals(lastUpdateCandidate)){lastUpdateCandidate=candidate;showNotice(ready?"Обновление "+result.get().version()+" скачано и проверено.":"Доступна версия "+result.get().version()+". Откройте «Пакеты и обновления Орбиты».");}
                    }else if(requested)showNotice("Более новых подходящих пакетов не найдено");
                });
            }catch(Exception ex){Platform.runLater(()->{if(!closed&&generation==updateCheckGeneration){if(finishUpdateCheck())error(ex);else if(!busy)showNotice("Не удалось проверить обновления. Орбита повторит попытку позже.");}});}
        });
    }
    private boolean finishUpdateCheck(){
        updateCheckThread=null;
        boolean requested=updateResultRequested;
        updateResultRequested=false;
        return requested;
    }
    private static Path packageRoot(){return Path.of(System.getProperty("user.home"),".orbita-packages");}
    private boolean packagesAllowed(){
        if(foreignComputer||extraWindow||store==null){showNotice("Пакеты доступны только в основном окне личного профиля");return false;}
        return true;
    }
    private void packageManager(){
        if(!packagesAllowed()||busy)return;
        work("Чтение пакетов…",()->new ReleasePackages(packageRoot()).list(),slots->{
            if(!packagesAllowed())return;
            Dialog<ButtonType> d=new Dialog<>();styleDialog(d);d.setTitle("Дополнительные приложения и обновления");
            ListView<ReleasePackages.Slot> list=new ListView<>();list.setId("orbita-packages-list");list.getItems().setAll(slots);list.setPlaceholder(new Label("Нет сохранённых пакетов"));list.setPrefSize(550,210);
            Label info=new Label("Выберите приложение, чтобы запустить его или удалить.");info.setWrapText(true);
            Label details=new Label();details.setWrapText(true);list.getSelectionModel().selectedItemProperty().addListener((o,old,x)->details.setText(x==null?"":x.manifest().description()+"\nПрава (заявлены издателем): "+String.join(", ",x.manifest().permissions())+"\nКлюч SHA-256: "+x.signer()));
            ButtonType add=new ButtonType("Из файла…"),github=new ButtonType("Каталог приложений"),launch=new ButtonType("Запустить"),remove=new ButtonType("Удалить");
            d.getDialogPane().setContent(new VBox(10,info,list,details));d.getDialogPane().getButtonTypes().addAll(add,github,launch,remove,ButtonType.CLOSE);
            d.getDialogPane().setPrefWidth(640);
            ((Button)d.getDialogPane().lookupButton(add)).setTooltip(new Tooltip("Импорт подписанного ZIP-пакета"));
            ((Button)d.getDialogPane().lookupButton(github)).setTooltip(new Tooltip("Выбрать пакет из GitHub Releases"));
            ((Button)d.getDialogPane().lookupButton(launch)).setTooltip(new Tooltip("Запустить выбранную версию приложения"));
            ((Button)d.getDialogPane().lookupButton(remove)).setTooltip(new Tooltip("Удалить выбранную сохранённую версию"));
            d.getDialogPane().lookupButton(launch).disableProperty().bind(javafx.beans.binding.Bindings.createBooleanBinding(()->{var x=list.getSelectionModel().getSelectedItem();return x==null||!"plugin".equals(x.manifest().kind());},list.getSelectionModel().selectedItemProperty()));
            d.getDialogPane().lookupButton(remove).disableProperty().bind(list.getSelectionModel().selectedItemProperty().isNull());
            var action=d.showAndWait().orElse(ButtonType.CLOSE);var selected=list.getSelectionModel().getSelectedItem();
            if(action==remove&&selected!=null&&packagesAllowed()&&confirm("Удалить сохранённый пакет?","Будет удалена только выбранная версия пакета. Данные приложения и другие версии останутся. Уже запущенный процесс не останавливается."))work("Удаление пакета…",()->{new ReleasePackages(packageRoot()).remove(selected);return null;},ignored->showNotice("Пакет удалён"));
            else if(action==add){FileChooser pick=new FileChooser();pick.setTitle("Подписанный пакет Орбиты");pick.getExtensionFilters().add(new FileChooser.ExtensionFilter("Пакет ZIP","*.zip"));File bundle=pickFile(pick,false);if(bundle!=null)packageImport(bundle.toPath());}
            else if(action==github)packageReleases();
            else if(action==launch&&selected!=null&&packagesAllowed()&&confirm("Запустить дополнительное приложение?","Это отдельный процесс с правами вашего пользователя ОС, не песочница. Запускайте только доверенный код. Продолжить?")){
                Path data=Path.of(System.getProperty("user.home"),".orbita-plugin-data",Disk.key(store.root.toString()));
                work("Проверка и запуск пакета…",()->new ReleasePackages(packageRoot()).launch(selected,data,WorkspaceBrand.BUILD),process->showNotice("Процесс приложения запущен"));
            }
        });
    }
    private record PackageTrust(java.security.PublicKey key,String channel){}
    private PackageTrust packageTrust(){
        FileChooser pick=new FileChooser();pick.setTitle("Доверенный открытый ключ издателя (Ed25519 DER)");File file=pickFile(pick,false);if(file==null)return null;
        try{
            var key=ReleasePackages.publicKey(file.toPath());
            if(!confirm("Проверка доверия","Сверьте этот отпечаток с независимым источником издателя. Не берите ключ из неизвестного пакета. SHA-256: "+ReleasePackages.fingerprint(key)))return null;
            ChoiceDialog<String> channel=new ChoiceDialog<>("preview",List.of("preview","stable"));styleDialog(channel);channel.setTitle("Канал пакета");channel.setHeaderText("Выберите канал");return channel.showAndWait().map(c->new PackageTrust(key,c)).orElse(null);
        }catch(Exception e){error(e);return null;}
    }
    private void packageImport(Path bundle){
        if(!packagesAllowed())return;var trust=packageTrust();if(trust==null)return;
        work("Проверка подписанного пакета…",()->new ReleasePackages(packageRoot()).stage(bundle,trust.key(),WorkspaceBrand.BUILD,trust.channel()),slot->showNotice("Пакет проверен и сохранён: "+slot));
    }
    private record ReleaseAsset(GitHubClient.Release release,GitHubClient.Asset asset){
        @Override public String toString(){return release.tag()+" / "+asset.name()+" ("+DownloadCenter.format(asset.size())+")";}
    }
    private void packageReleases(){
        if(!packagesAllowed())return;
        final GitHubClient.Repo repo=GitHubClient.Repo.parse(UPDATE_REPO);
        work("Проверка GitHub Releases…",()->{try(var client=new GitHubClient(java.net.URI.create("https://api.github.com"),"")){return client.releases(repo).stream().flatMap(rel->rel.assets().stream().filter(asset->asset.name().toLowerCase(Locale.ROOT).endsWith(".zip")).map(asset->new ReleaseAsset(rel,asset))).toList();}},assets->{
            if(assets.isEmpty()){showNotice("Подходящих ZIP-пакетов не найдено");return;}
            ChoiceDialog<ReleaseAsset> choose=new ChoiceDialog<>(assets.getFirst(),assets);styleDialog(choose);choose.setTitle("Пакеты релизов");choose.setHeaderText(repo.toString());var selected=choose.showAndWait();if(selected.isEmpty())return;
            var trust=packageTrust();if(trust==null||!packagesAllowed())return;var asset=selected.get().asset();
            work("Загрузка и проверка пакета…",()->{
                Path temp=Files.createTempDirectory("orbita-release-");
                try(var client=new GitHubClient(java.net.URI.create("https://api.github.com"),"")){Path bundle=client.asset(repo,asset,temp,temp);return new ReleasePackages(packageRoot()).stage(bundle,trust.key(),WorkspaceBrand.BUILD,trust.channel());}
                finally{try(var paths=Files.walk(temp)){for(Path path:paths.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(path);}}
            },slot->showNotice("Пакет проверен и сохранён: "+slot));
        });
    }
    private Node settingsPage(){
        VBox v=base("Настройки","Оформление и организация рабочей среды");ComboBox<UiLanguage> language=new ComboBox<>();language.getItems().setAll(UiLanguage.values());language.setValue(UiLanguage.current());sizeControl(language);language.setOnAction(e->{if(language.getValue()!=null){UiLanguage.select(language.getValue());sound(NotificationSounds.Event.SETTING_TOGGLE);status.setText(UiLanguage.text("Язык интерфейса изменён"));}});v.getChildren().addAll(localizedLabel("Основные","section-title"),localizedLabel("Язык интерфейса",null),language,localizedLabel("О программе","section-title"),localizedButton("Проверить обновления",null,()->checkUpdateMetadata(true)),localizedButton("Техническая информация",null,()->{var screen=stage.getOutputScaleX();Alert a=new Alert(Alert.AlertType.INFORMATION,WorkspaceBrand.TITLE+"\nСборка: "+WorkspaceBrand.BUILD+"\nОС: "+System.getProperty("os.name")+" "+System.getProperty("os.arch")+"\nJavaFX: "+System.getProperty("javafx.runtime.version")+"\nJava: "+System.getProperty("java.version")+"\nМасштаб окна: "+screen+" × "+stage.getOutputScaleY()+"\nМасштаб рендера: "+stage.getRenderScaleX()+" × "+stage.getRenderScaleY()+"\nШрифт кода: "+AppearanceFonts.codeFamily());styleDialog(a);UiLanguage.title(a,"Техническая информация");a.show();}));
        ComboBox<String> presets=new ComboBox<>();presets.setId("theme-presets");presets.setPrefWidth(285);presets.setMinWidth(0);presets.getStyleClass().add("toolbar-control");sizeControl(presets);refreshPresets(presets);presets.setCellFactory(l->themeCell());presets.setButtonCell(themeCell());
        presets.setOnAction(e->{if(updatingPresets)return;String chosen=presets.getValue();if(!themeChoices.containsKey(chosen)){refreshPresets(presets);return;}try{if(backgroundAppearance.editing()){refreshPresets(presets);return;}if(chosen.startsWith("Моя: ")){var stored=themeRepository.background(chosen.substring(5));if(stored.isPresent()){backgroundAppearance.restore(stored.get());for(FxWorkspace w:windows)if(w!=this&&w.backgroundAppearance!=null)w.backgroundAppearance.reload();}}apply(themeChoices.get(chosen));}catch(Exception ex){error(ex);refreshPresets(presets);}});
        Button generate=localizedButton("Тема по цвету",null,()->generatorDialog(presets));generate.setId("theme-generate");
        Button manual=localizedButton("Настроить вручную",null,()->themeEditor(presets));manual.setId("theme-manual");
        Button save=localizedButton("Сохранить в мои темы",null,()->savePersonal(presets));save.setId("theme-save");
        Button remove=localizedButton("Удалить из моих тем",null,()->{String n=presets.getValue();if(n!=null&&n.startsWith("Моя: ")&&confirm("Удалить тему","Удалить сохранённую тему? Текущее оформление останется.")){themeRepository.remove(n.substring(5));refreshPresets(presets);}});
        remove.disableProperty().bind(javafx.beans.binding.Bindings.createBooleanBinding(()->presets.getValue()==null||!presets.getValue().startsWith("Моя: "),presets.valueProperty()));
        Label hint=localizedLabel("Выберите готовую тему или создайте палитру по одному цвету. Все цвета можно изменить вручную.","muted");hint.setWrapText(true);
        v.getChildren().addAll(localizedLabel("Темы и оформление","section-title"),new FlowPane(8,8,localizedLabel("Тема",null),presets,generate,manual),hint,new FlowPane(8,8,save,remove,localizedButton("Импорт",null,()->importTheme(presets)),localizedButton("Экспорт",null,this::exportTheme)),iconSettings(),headingFontSetting(),localizedButton("Фоновые изображения",null,this::editBackground),localizedLabel("Анимации","section-title"),motion,motionSettings(),
            localizedLabel("Звук","section-title"),new SoundAppearance().view(),
            localizedLabel("Рабочая среда","section-title"),preferencesRow(),localizedLabel("Уведомления","section-title"),reminderSettings(),localizedButton("История уведомлений",null,this::notificationHistory),localizedLabel("Автоматизация","section-title"),localizedButton("Автоматизация загрузок",null,this::automationSettings),localizedLabel("Резервирование","section-title"),new FlowPane(8,8,localizedButton("Экспорт профиля","upload",()->exportArchive(true,true)),localizedButton("Импорт профиля","download",this::restoreArchive)),localizedButton("Настроить резервное копирование",null,this::archiveSettings),localizedLabel("Файлы и директории","section-title"),localizedButton("Настроить меню создания",null,this::configureCreation),localizedButton("История изменений",null,this::changeHistory),versionWatcherSettings(),storageSummary(),rename,grouping,row(localizedButton("Выбрать корень",null,this::chooseRoot),localizedButton("Открыть корень",null,()->{if(store!=null)external(store.root);})),localizedLabel("Настройки применяются к новым загрузкам.","muted"));
        v.getChildren().addAll(localizedLabel("Мой профиль","section-title"),accountSettings(),localizedLabel("Учебный процесс","section-title"),localizedButton("Цвета предметов",null,this::subjectColorSettings),localizedButton("Шаблоны именования",null,this::assignmentNamingSettings),localizedLabel("Облачные хранилища","section-title"),cloudSettings(),localizedLabel("Производительность","section-title"),performanceSettings(),localizedLabel("Дополнительные приложения","section-title"),localizedButton("Пакеты и обновления Орбиты",null,this::packageManager));return SettingsNavigation.create(v,()->theme,animations);
    }

    private VersionWatcher versionWatcher;
    private void stopVersionWatcher(){if(versionWatcher!=null){versionWatcher.close();versionWatcher=null;}}
    private void startVersionWatcher(){
        if(extraWindow||closed||store==null||foreignComputer||Boolean.getBoolean("jw.demo")||!prefs.getBoolean("versions.auto",true)||versionWatcher!=null)return;
        var ws=store;
        try{versionWatcher=new VersionWatcher(ws.root,ex->Platform.runLater(()->{if(!closed&&store==ws&&versionWatcher!=null)status.setText("Автоматические версии: "+Objects.toString(ex.getMessage(),"Ошибка"));}),true);}
        catch(IOException ex){status.setText("Автоматические версии: "+ex.getMessage());}
    }
    private Node versionWatcherSettings(){
        CheckBox auto=new CheckBox("Автоматические версии отслеживаемых файлов");
        auto.setSelected(prefs.getBoolean("versions.auto",true));
        auto.setDisable(foreignComputer||extraWindow);
        auto.setTooltip(new Tooltip("Документы и код до 8 МиБ обнаруживаются автоматически. До 2000 файлов. Для других файлов сохраните первую версию вручную. Служебные и известные секретные файлы исключены."));
        auto.setOnAction(e->{prefs.putBoolean("versions.auto",auto.isSelected());saveProfileSettings();if(auto.isSelected())startVersionWatcher();else stopVersionWatcher();});
        return auto;
    }
    private VBox accountSettingsPane;
    private VBox profileIdentityPane,profileConnectionsPane;
    private WorkspaceStore profileEditorStore;
    private boolean profileEditing;
    private void openProfileSettings(){openSettingsSection("settings-profile");}
    private void openSettingsSection(String id){show("Настройки");Node nav=root.lookup("#"+id);if(nav instanceof ToggleButton b)b.fire();}
    private Node accountSettings(){
        accountSettingsPane=new VBox(18);accountSettingsPane.getStyleClass().add("account-panel");
        profileIdentityPane=new VBox(10);profileConnectionsPane=new VBox(10);profileEditorStore=null;profileEditing=false;
        accountSettingsPane.getChildren().addAll(profileIdentityPane,localizedLabel("Подключённые аккаунты","section-title"),profileConnectionsPane);
        refreshAccountSettings();return accountSettingsPane;
    }
    private Node accountCard(String title,String description,String icon,Node... actions){
        Label name=label(title,null);name.setStyle("-fx-font-weight:bold;");Label text=label(description,"muted");text.setWrapText(true);
        VBox details=new VBox(4,name,text);details.setMinWidth(0);HBox top=row(Icons.icon(icon,24),details);HBox.setHgrow(details,Priority.ALWAYS);
        VBox card=new VBox(10,top);card.getStyleClass().add("account-card");if(actions.length>0)card.getChildren().add(new FlowPane(8,8,actions));return card;
    }
    private void refreshAccountSettings(){
        if(accountSettingsPane==null)return;
        if(profileEditorStore!=store){profileEditing=false;profileEditorStore=store;}
        if(!profileEditing){
            String name=profileInfo==null||profileInfo.name().isBlank()?account.getText():profileInfo.name();
            Label display=label(name,"section-title");display.setWrapText(true);
            Label context=label(foreignComputer?"Общественный компьютер":"Персональный профиль","muted");
            Node avatar=Icons.icon("circle-user",42);
            if(store!=null&&Files.isRegularFile(OrbitaProfile.avatar(store.root),LinkOption.NOFOLLOW_LINKS)){var photo=new javafx.scene.image.ImageView(new javafx.scene.image.Image(OrbitaProfile.avatar(store.root).toUri().toString(),64,64,true,true,true));photo.setFitWidth(64);photo.setFitHeight(64);photo.setPreserveRatio(true);avatar=photo;}
            FlowPane actions=new FlowPane(8,8,localizedButton("Редактировать профиль","pencil",this::editProfile));
            actions.getChildren().add(signedIn()?localizedButton(foreignComputer?"Завершить гостевой сеанс":"Выйти из профиля","log-in",this::logout):localizedButton("Войти","log-in",()->login(true)));
            profileIdentityPane.getChildren().setAll(row(avatar,new VBox(4,display,context)),actions);
        }
        boolean savedAcademy=store!=null&&!foreignComputer&&AcademySessionStore.available(store.root);
        String academyState=source!=null?"Подключена - "+source.profile().name():savedAcademy?"Сохранённая сессия - нет соединения":offlineProfile?"Офлайн - требуется повторный вход":"Не подключена";
        Node academyAction=source!=null?localizedButton("Обновить задания",null,this::sync):savedAcademy?localizedButton("Восстановить соединение",null,()->reconnectAcademy(true)):localizedButton("Подключить учебный журнал",null,this::login);
        profileConnectionsPane.getChildren().setAll(accountCard("Академия ТОП",academyState,"graduation-cap",academyAction));
        for(var provider:CloudOAuth.Provider.values()){
            var linked=profileInfo==null?List.<Map.Entry<String,String>>of():profileInfo.accounts().entrySet().stream().filter(a->a.getKey().startsWith(provider.name()+":")).toList();
            boolean manageable=store!=null&&!foreignComputer&&CloudProfiles.managed(cloudBase(),store.root);
            if(linked.isEmpty()){
                boolean link=manageable||foreignComputer;
                Button add=localizedButton((link?"Подключить ":"Войти через ")+provider.identity,null,()->cloudSignIn(provider,foreignComputer,link));
                add.setId("connect-account-"+provider.name());
                add.setGraphic(ServiceMarks.mark(provider,false,19));profileConnectionsPane.getChildren().add(add);continue;
            }
            for(var entry:linked){
                String id=entry.getKey().substring(provider.name().length()+1);
                boolean primary=profileInfo.primaryProvider().equals(provider.name())&&profileInfo.primaryId().equals(id);
                Label title=label(provider.identity+(primary?"  ·  Основной аккаунт":""),"section-title");title.setWrapText(true);
                Label owner=label(entry.getValue(),"muted");owner.setWrapText(true);
                FlowPane commands=new FlowPane(6,6);
                if(!cloudDrives.containsKey(provider)){
                    Button reconnect=localizedButton("Войти через "+provider.identity,"log-in",()->cloudConnect(provider,id));
                    reconnect.setId("reconnect-"+provider.name()+"-"+(primary?"primary":"linked"));
                    commands.getChildren().add(reconnect);
                }
                commands.getChildren().add(localizedButton("Настройки диска","settings",()->openSettingsSection("settings-cloud")));
                if(manageable){
                    commands.getChildren().add(localizedButton("Добавить другой аккаунт","plus",()->cloudSignIn(provider,false,true)));
                    if(!primary){
                        commands.getChildren().add(localizedButton("Сделать основным","star",()->selectPrimaryAccount(provider,id)));
                        if(!CloudProfiles.defaultRoot(cloudBase(),provider,id).equals(store.root))
                            commands.getChildren().add(localizedButton("Отвязать","unlink",()->unlinkAccount(provider,id)));
                    }
                }
                var details=new DisclosurePane("Управление",commands,animations);
                details.headerId("manage-"+provider.name()+"-"+(primary?"primary":"linked"));
                VBox card=new VBox(7,row(ServiceMarks.mark(provider,false,25),new VBox(2,title,owner)),details);
                card.getStyleClass().add(primary?"primary-account":"account-card");
                if(primary)profileConnectionsPane.getChildren().add(0,card);else profileConnectionsPane.getChildren().add(card);
            }
        }
        if(repositoryBrowser!=null)profileConnectionsPane.getChildren().add(accountCard("GitHub","Управление подключением GitHub для этого профиля","github",localizedButton("Управление аккаунтом GitHub",null,repositoryBrowser::manageAccount)));
    }
    private boolean accountChangeReady(){
        if(!canChangeProfile()||store==null||foreignComputer)return false;
        for(var p:CloudOAuth.Provider.values())if(cloudDrives.containsKey(p)||Files.exists(CloudProfiles.tokenFile(store.root,p),LinkOption.NOFOLLOW_LINKS)||prefs.getBoolean(workSyncKey(p),false)){
            showNotice("Сначала выключите синхронизацию рабочих файлов и отключите все облачные диски.");return false;
        }
        return true;
    }
    private void selectPrimaryAccount(CloudOAuth.Provider provider,String id){
        if(!accountChangeReady())return;
        if(!confirm("Изменить основной аккаунт?","Смена основного аккаунта меняет диск, используемый для будущих ревизий и синхронизации. Старые облачные файлы и резервные копии не переносятся и не удаляются. Защищённый вход на новом диске надо настроить отдельно. Продолжить?"))return;
        var ws=store;work("Изменение основного аккаунта…",()->{var next=OrbitaProfile.open(ws.root).primary(provider,id);next.save(ws.root);CloudAcademyCredentials.clearDeviceKey(ws.root);return next;},next->{profileInfo=next;refreshAccountSettings();showNotice("Основной аккаунт изменён. Подключите выбранный диск.");});
    }
    private void unlinkAccount(CloudOAuth.Provider provider,String id){
        if(!accountChangeReady())return;
        if(!confirm("Отвязать дополнительный аккаунт?","Вход через него перестанет открывать этот профиль. Файлы профиля и облачные файлы не удаляются."))return;
        var ws=store;work("Отвязка аккаунта…",()->{CloudProfiles.unlink(cloudBase(),ws.root,provider,id);return OrbitaProfile.open(ws.root);},next->{profileInfo=next;refreshAccountSettings();showNotice("Дополнительный аккаунт отвязан");});
    }
    private Node performanceSettings(){
        VBox box=new VBox(10);ComboBox<PerformancePolicy.Mode> mode=new ComboBox<>();mode.getItems().setAll(PerformancePolicy.Mode.values());mode.setValue(PerformancePolicy.mode());sizeControl(mode);
        Label limits=label("","muted"),stats=label("","muted"),observed=label("","muted");limits.setWrapText(true);stats.setWrapText(true);observed.setWrapText(true);Runnable describe=()->{var p=PerformancePolicy.mode();limits.setText("Кэш миниатюр: "+p.thumbnailBytes/(1024*1024)+" МиБ; PDF: "+p.pdfBytes/(1024*1024)+" МиБ; фоновые миниатюры: "+p.thumbnailWorkers+"; повторная проверка папки: "+p.pollSeconds+" с.");};
        ProcessStatistics statistics=new ProcessStatistics();var sampling=new java.util.concurrent.atomic.AtomicBoolean();Runnable sample=()->{observed.setText(PerformanceMetrics.summary(PerformancePolicy.mode()));if(!sampling.compareAndSet(false,true))return;Thread.ofVirtual().name("orbita-process-statistics").start(()->{try{var measured=statistics.sample();Platform.runLater(()->{sampling.set(false);if(closed)return;stats.setText(measured.describe()+"\n"+FxLatencyMonitor.summary()+"\nКэш миниатюр окна: "+filePresentation.cacheBytes()/1024+" КиБ; запросов: "+filePresentation.pending()+"\nКэш PDF: "+PdfPreview.cacheBytes()/1024+" КиБ");});}catch(RuntimeException ex){sampling.set(false);}});};
        mode.setOnAction(e->{if(mode.getValue()==null)return;PerformancePolicy.select(mode.getValue(),prefs);for(FxWorkspace w:List.copyOf(windows)){w.filePresentation.configure();if(w.refresh!=null){w.refresh.stop();w.refresh.getKeyFrames().setAll(new KeyFrame(Duration.seconds(PerformancePolicy.mode().pollSeconds),a->{if(w.page.equals("Директории")&&!w.busy&&!w.marqueeDragging&&w.pendingRename==null&&w.dragged.isEmpty()){w.scan();w.scanSecond();}}));w.refresh.play();}}PdfPreview.trimCache();describe.run();sample.run();if(PerformancePolicy.mode().prewarm)Thread.ofVirtual().start(PreviewEngine::prewarm);});
        describe.run();sample.run();DisclosurePane details=new DisclosurePane("Технические параметры",new VBox(8,limits,stats),animations);var ticker=new Timeline(new KeyFrame(Duration.seconds(1),e->sample.run()));ticker.setCycleCount(Animation.INDEFINITE);Runnable visible=()->{if(details.getScene()!=null&&details.expanded()){sample.run();ticker.play();}else ticker.stop();};details.expandedProperty().addListener((o,a,b)->visible.run());details.sceneProperty().addListener((o,a,b)->visible.run());Label diagnostic=label("","muted");diagnostic.setWrapText(true);
        Button runTest=localizedButton("Проверить производительность",null,()->{});PerformanceMetrics.observe(observed);
        runTest.setOnAction(e->{runTest.setDisable(true);diagnostic.setText("Замер 5 секунд. Можно продолжать работу…");var modeAtStart=PerformancePolicy.mode();Thread.ofVirtual().start(()->{
            try{ProcessStatistics measurement=new ProcessStatistics();var first=measurement.sample();Thread.sleep(5000);var last=measurement.sample();String result="Режим: "+modeAtStart+"\n"+last.describe()+"\nПиковое использование между отсчётами не измеряется. Рекомендация требует сравнения режимов в одинаковой нагрузке.";Platform.runLater(()->{if(!closed){diagnostic.setText(result);runTest.setDisable(false);}});}
            catch(InterruptedException ex){Thread.currentThread().interrupt();Platform.runLater(()->{runTest.setDisable(false);diagnostic.setText("Замер прерван");});}
        });});
        box.getChildren().addAll(localizedLabel("Режим работы",null),mode,label("Замеры реальных открытий документов в выбранном режиме. Подготовка и размещение измеряются отдельно; вывод кадра монитором не измеряется.","muted"),observed,runTest,diagnostic,localizedButton("Обновить показатели",null,sample),details,localizedButton("Очистить кэш предпросмотра",null,()->{filePresentation.clearCache();TileNameCache.clear();PdfPreview.clearCache();PoiSpreadsheet.clearCache();OfficePreview.clearWordCache();sample.run();}));return box;
    }

    private String assignmentName(Homework h,String ext){
        AssignmentNames.Template template;try{template=AssignmentNames.Template.valueOf(prefs.get("assignment.name.default","TITLE"));}catch(IllegalArgumentException ex){template=AssignmentNames.Template.TITLE;}
        return AssignmentNames.name(h,template,profileInfo==null?"":profileInfo.name(),ext);
    }
    private void assignmentNamingSettings(){
        ChoiceDialog<AssignmentNames.Template> d=new ChoiceDialog<>(AssignmentNames.Template.valueOf(prefs.get("assignment.name.default","TITLE")),List.of(AssignmentNames.Template.values()));styleDialog(d);d.setTitle("Шаблон имени задания");d.setHeaderText(null);d.showAndWait().ifPresent(t->prefs.put("assignment.name.default",t.name()));
    }
    private void subjectColorSettings(){
        if(store==null)return;Dialog<ButtonType> d=new Dialog<>();styleDialog(d);d.setTitle("Цвета предметов");
        ComboBox<SubjectColors.Mode> mode=new ComboBox<>();mode.getItems().setAll(SubjectColors.Mode.values());mode.setValue(SubjectColors.mode(prefs));mode.setConverter(new javafx.util.StringConverter<>(){public String toString(SubjectColors.Mode m){return m==null?"":switch(m){case NEUTRAL->"Без цветов";case ACCENT->"Цветные акценты";case TILE->"Цветные плитки";};}public SubjectColors.Mode fromString(String s){return null;}});
        VBox list=new VBox(8,new Label("Режим оформления"),mode);Map<String,ColorPicker> colors=new LinkedHashMap<>();Set<String> reset=new HashSet<>();
        for(String subject:all.stream().map(Homework::subject).distinct().sorted().toList()){ColorPicker picker=new ColorPicker(Color.web(SubjectColors.raw(prefs,subject)));colors.put(subject,picker);picker.setOnAction(e->reset.remove(subject));Button auto=localizedButton("Автоматически",null,()->{reset.add(subject);picker.setValue(Color.web(SubjectColors.automatic(subject)));});Label name=new Label(subject);name.setWrapText(true);HBox.setHgrow(name,Priority.ALWAYS);list.getChildren().add(row(name,picker,auto));}
        ScrollPane scroll=new ScrollPane(list);scroll.setFitToWidth(true);scroll.setPrefViewportHeight(390);d.getDialogPane().setContent(scroll);d.getDialogPane().getButtonTypes().addAll(ButtonType.OK,ButtonType.CANCEL);
        if(d.showAndWait().orElse(ButtonType.CANCEL)==ButtonType.OK){prefs.put("subject.mode",mode.getValue().name());for(var e:colors.entrySet()){Color c=e.getValue().getValue();SubjectColors.set(prefs,e.getKey(),reset.contains(e.getKey())?null:String.format(Locale.ROOT,"#%02x%02x%02x",Math.round(c.getRed()*255),Math.round(c.getGreen()*255),Math.round(c.getBlue()*255)));}saveProfileSettings();filter();if(academic!=null)academic.sync(all);}
    }
    private void editProfile(){
        if(store==null||busy||profileInfo==null||profileIdentityPane==null)return;
        WorkspaceStore ws=store;OrbitaProfile p=profileInfo;profileEditing=true;profileEditorStore=ws;
        TextField first=new TextField(p.firstName()),last=new TextField(p.lastName()),display=new TextField(p.displayName());
        first.setId("profile-first-name");last.setId("profile-last-name");display.setId("profile-display-name");
        var avatar=new javafx.scene.image.ImageView();avatar.setFitWidth(96);avatar.setFitHeight(96);avatar.setPreserveRatio(true);
        Path existing=OrbitaProfile.avatar(ws.root);if(Files.isRegularFile(existing,LinkOption.NOFOLLOW_LINKS))avatar.setImage(new javafx.scene.image.Image(existing.toUri().toString(),96,96,true,true,true));
        final Path[] selected={null};Slider zoom=new Slider(1,3,1);zoom.setDisable(true);
        Button image=localizedButton("Выбрать аватарку",null,()->{FileChooser chooser=new FileChooser();chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Изображения","*.png","*.jpg","*.jpeg"));File f=pickFile(chooser,false);if(f!=null){selected[0]=f.toPath();avatar.setImage(new javafx.scene.image.Image(f.toURI().toString(),256,256,true,true,true));zoom.setDisable(false);}});
        zoom.valueProperty().addListener((o,a,b)->{var img=avatar.getImage();if(img!=null&&img.getWidth()>0&&img.getHeight()>0){double side=Math.min(img.getWidth(),img.getHeight())/b.doubleValue();avatar.setViewport(new javafx.geometry.Rectangle2D((img.getWidth()-side)/2,(img.getHeight()-side)/2,side,side));}});
        Button save=localizedButton("Сохранить",null,()->{if(store!=ws)return;var edited=p.edit(first.getText(),last.getText(),display.getText());Path newAvatar=selected[0];double factor=zoom.getValue();work("Сохранение профиля…",()->{if(newAvatar!=null)OrbitaProfile.saveAvatar(ws.root,newAvatar,factor);edited.save(ws.root);return edited;},value->{if(store==ws){profileInfo=value;profileEditing=false;account.setText(value.name().isBlank()?"Профиль Орбиты":value.name());refreshAccountSettings();}});});
        Button cancel=localizedButton("Отмена",null,()->{profileEditing=false;refreshAccountSettings();});
        GridPane fields=new GridPane();fields.setHgap(12);fields.setVgap(8);ColumnConstraints c=new ColumnConstraints();c.setPercentWidth(50);ColumnConstraints c2=new ColumnConstraints();c2.setPercentWidth(50);fields.getColumnConstraints().addAll(c,c2);fields.add(localizedLabel("Имя",null),0,0);fields.add(localizedLabel("Фамилия",null),1,0);fields.add(first,0,1);fields.add(last,1,1);fields.add(localizedLabel("Отображаемое имя",null),0,2,2,1);fields.add(display,0,3,2,1);
        profileIdentityPane.getChildren().setAll(row(avatar,new VBox(8,image,localizedLabel("Масштаб обрезки",null),zoom)),fields,new FlowPane(8,8,save,cancel));
    }

    private void openOAuthBrowser(String url){
        var opened=new java.util.concurrent.FutureTask<Void>(()->{getHostServices().showDocument(url);return null;});
        Platform.runLater(opened);
        try{opened.get(15,java.util.concurrent.TimeUnit.SECONDS);}catch(InterruptedException ex){opened.cancel(false);Thread.currentThread().interrupt();throw new IllegalStateException("Авторизация отменена",ex);}catch(Exception ex){opened.cancel(false);throw new IllegalStateException("Не удалось открыть системный браузер",ex);}
    }
    private Path cloudBase(){return WorkspaceBrand.root(prefs,false).toAbsolutePath().normalize();}
    private record CloudLogin(Session session,CloudDrive drive,CloudOAuth.Provider provider,OrbitaProfile linkedProfile){}
    private boolean ensureRegistration(CloudOAuth.Provider provider,CloudOAuth.Purpose purpose){
        var config=CloudOAuth.Config.load(provider,purpose);
        if(config.configured())return true;
        loginFailure(config.configurationMessage());
        return false;
    }
    private void cloudSignIn(CloudOAuth.Provider provider,boolean temporary,boolean link){cloudSignIn(provider,temporary,link,null);}
    private void cloudSignIn(CloudOAuth.Provider provider,boolean temporary,boolean link,Boolean restoreRequested){
        if(busy||!canChangeProfile())return;
        if(!link&&store!=null&&(source!=null||offlineProfile||externalProfile||foreignComputer)){showNotice("Сначала выйдите из текущего профиля");return;}
        if(!ensureRegistration(provider,Boolean.TRUE.equals(restoreRequested)?CloudOAuth.Purpose.DRIVE:CloudOAuth.Purpose.IDENTITY))return;
        var identityConfig=CloudOAuth.Config.load(provider,CloudOAuth.Purpose.IDENTITY);
        var diskConfig=CloudOAuth.Config.load(provider,CloudOAuth.Purpose.DRIVE);
        Path base=cloudBase();WorkspaceStore previous=store;
        boolean guestLink=link&&foreignComputer;
        if(link&&(previous==null||!guestLink&&!CloudProfiles.managed(base,previous.root))){showNotice("Связывание доступно для постоянного профиля аккаунта");return;}
        if(restoreRequested==null){
            var prompt=new Dialog<ButtonType>();styleDialog(prompt);
            prompt.setTitle((link?"Подключить ":"Войти через ")+provider.identity);
            var proceed=new ButtonType("Продолжить",ButtonBar.ButtonData.OK_DONE);
            var access=new CheckBox("Подключить "+provider.disk);
            access.setId("account-drive-access");access.setSelected(diskConfig.configured());
            access.setDisable(!diskConfig.configured());
            Label purpose=cloudHint(guestLink?"Вы останетесь в Академии. Связь с аккаунтом и доступ к диску действуют только до выхода.":
                link?"Через этот аккаунт можно будет открыть текущий профиль. Данные входа в Академию сохранятся на основном диске, если он ещё не подключён. Файлы разных профилей не объединяются.":
                "Орбита сможет найти на диске настройки, заметки и сохранённый вход в Академию.");
            Label details=cloudHint(!diskConfig.configured()?"Диск недоступен в этой сборке. Можно войти без него.":
                "Браузер запросит разрешение на доступ к файлам. Снимите отметку, чтобы войти без диска.");
            var panel=new VBox(10,purpose,access,details);panel.setPrefWidth(390);
            prompt.getDialogPane().setContent(panel);
            prompt.getDialogPane().getButtonTypes().addAll(proceed,ButtonType.CANCEL);
            if(prompt.showAndWait().orElse(ButtonType.CANCEL)!=proceed)return;
            restoreRequested=access.isSelected();
        }
        boolean restore=restoreRequested;
        OrbitaProfile currentProfile=profileInfo;
        var config=restore?diskConfig:identityConfig;var archive=archiveEngine();var oauthCancel=new java.util.concurrent.atomic.AtomicBoolean();
        if(activeLoginView!=null&&!link)activeLoginView.pending("Завершите вход через "+provider.identity+" в браузере.",true);
        work("Вход через "+provider.identity+"…",()->{
            Files.createDirectories(base);var token=CloudOAuth.authorize(config,this::openOAuthBrowser,oauthCancel::get);var id=CloudOAuth.identity(config,token);CloudOAuth.checkCancelled(oauthCancel::get);Platform.runLater(()->noticeCancel.setVisible(false));
            if(link){
                CloudDrive drive=restore?new CloudDrive(config,token):null;
                if(!guestLink&&drive!=null)prepareDrive(drive);
                OrbitaProfile linked=CloudProfiles.attachIdentity(base,previous.root,currentProfile,provider,id,guestLink);
                if(!guestLink&&restore)try{CloudProfiles.save(previous.root,provider,token,false);}
                catch(Exception ignored){Platform.runLater(()->showNotice("Диск доступен до выхода. Сохранить вход на компьютере не удалось."));}
                return new CloudLogin(null,drive,provider,linked);}
            Path profile=temporary?null:CloudProfiles.resolve(base,provider,id.id());if(temporary){Path folder=base.resolve("Temporary");Files.createDirectories(folder);profile=folder.resolve("session-"+UUID.randomUUID());}
            CloudDrive drive=restore?new CloudDrive(config,token):null;
            if(drive!=null)prepareDrive(drive);
            if(drive!=null&&!Files.exists(profile,LinkOption.NOFOLLOW_LINKS)){
                var folders=drive.existingWorkspaceFolders();if(folders.isPresent()){
                    var remote=ProfileRevisions.cloud(drive,folders.get().system());var revision=ProfileRevisions.head(remote);
                    if(revision.isPresent())ProfileRevisions.restore(remote,revision.get(),profile,archive,provider,id.id());
                }
            }
            WorkspaceStore ws=new WorkspaceStore(profile);Path marker=ws.root.resolve(".journal/external-profile");if(!Files.exists(marker,LinkOption.NOFOLLOW_LINKS))Files.writeString(marker,provider.name(),StandardOpenOption.CREATE_NEW);
            OrbitaProfile.open(ws.root).bind(provider,id.id(),id.name()).save(ws.root);
            if(drive!=null)try{CloudProfiles.save(ws.root,provider,token,temporary);}catch(Exception ex){Platform.runLater(()->showNotice("Сессия диска доступна только до выхода"));}
            List<Homework> tasks=ws.cachedHomework();TopAcademySource src=null;
            if(!temporary&&AcademySessionStore.available(ws.root))try{src=AcademySessionStore.restore(ws.root);}catch(Exception ignored){}
            if(src==null&&drive!=null)try{
                var bound=OrbitaProfile.open(ws.root);
                CloudDrive primary=null;
                if(bound.primaryProvider().equals(provider.name())&&bound.primaryId().equals(id.id()))primary=drive;
                else if(!temporary&&!bound.primaryProvider().isBlank()&&bound.accounts().containsKey(provider.name()+":"+id.id())){
                    // A secondary login can only reuse the primary drive already authorised on this PC.
                    var owner=CloudOAuth.Provider.valueOf(bound.primaryProvider());
                    var saved=CloudProfiles.load(ws.root,owner,false);
                    if(saved!=null){
                        primary=new CloudDrive(CloudOAuth.Config.load(owner,CloudOAuth.Purpose.DRIVE),saved);
                        verifiedPrimary(ws,primary);
                    }
                }
                if(primary!=null){
                    var folders=primary.existingWorkspaceFolders();
                    if(folders.isPresent()){
                        String system=folders.get().system();
                        try{src=CloudAcademySession.restore(CloudAcademySession.cloud(primary,system),bound,ws.root,temporary);}
                        catch(TopAcademySource.AuthException expired){/* normal re-login below */}
                        if(src==null&&!temporary&&CloudAcademyCredentials.hasDeviceKey(ws.root))
                            src=CloudAcademyCredentials.restore(CloudAcademyCredentials.cloud(primary,system),bound,ws.root,false);
                    }
                }
            }catch(Exception ex){Platform.runLater(()->showNotice("Не удалось восстановить сессию Академии. Войдите в учебный журнал повторно."));}
            if(src!=null&&drive!=null&&!temporary)try{
                var credentials=AcademySessionStore.active(src);var bound=OrbitaProfile.open(ws.root);
                if(credentials!=null&&bound.primaryProvider().equals(provider.name())&&bound.primaryId().equals(id.id())){
                    var folders=drive.existingWorkspaceFolders();
                    if(folders.isPresent()){
                        var remote=CloudAcademySession.cloud(drive,folders.get().system());
                        var saved=CloudAcademySession.read(remote,bound,ws.root);
                        if(saved!=null&&!saved.renewable())CloudAcademySession.save(remote,bound,ws.root,src.sessionToken(),credentials.username(),credentials.password());
                    }
                }
            }catch(Exception ignored){/* do not disrupt an active Academy session */}
            return new CloudLogin(new Session(ws,src,tasks,src==null&&(!tasks.isEmpty()||AcademySessionStore.available(ws.root))),drive,provider,null);
        },result->{if(link){if(store!=previous)return;profileInfo=result.linkedProfile();if(result.drive()!=null)cloudDrives.put(provider,result.drive());refreshCloudLabels();showNotice(guestLink?"Аккаунт подключён на время гостевого сеанса":"Аккаунт связан с профилем");if(!guestLink&&result.drive()!=null)seedCloudProfile(previous,result.drive(),()->{
                    if(store==previous&&source!=null&&profileInfo!=null&&profileInfo.primaryProvider().equals(provider.name()))
                        savePortableAcademySession(previous,result.drive(),source);
                });return;}Session session=result.session();foreignComputer=temporary;prefs.putBoolean("welcomeCompleted",true);if(temporary)prefs.remove("lastProfileRoot");else prefs.put("lastProfileRoot",session.store().root.toString());install(session);if(result.drive()!=null){cloudDrives.put(provider,result.drive());refreshCloudLabels();}show("Директории");Runnable afterLogin=()->{if(store!=session.store())return;if(session.source()!=null)Platform.runLater(this::sync);else Platform.runLater(this::offerAcademy);};if(result.drive()!=null&&!temporary)seedCloudProfile(session.store(),result.drive(),afterLogin);else afterLogin.run();},ex->{if(activeLoginView!=null&&!link)loginFailure(oauthCancel.get()?"Авторизация отменена. Выберите способ входа.":(ex instanceof CloudOAuth.TokenFailure||ex instanceof CloudOAuth.AuthorizationFailure)?ex.getMessage():"Не удалось завершить вход через "+provider.identity+". Проверьте доступ и повторите попытку.");else if(ex instanceof java.io.InterruptedIOException&&oauthCancel.get())showNotice("Авторизация отменена");else error(ex);});
        cancellation=oauthCancel;noticeCancel.setDisable(false);noticeCancel.setVisible(true);
    }
    private void seedCloudProfile(WorkspaceStore ws,CloudDrive drive,Runnable done){
        if(store!=ws||foreignComputer||profileInfo==null||!profileInfo.primaryProvider().equals(drive.config.provider().name())){done.run();return;}
        saveProfileSettings();if(academic!=null)academic.flush();var archive=archiveEngine();
        work("Подготовка облачного профиля…",()->{
            var profile=verifiedPrimary(ws,drive);var folders=drive.workspaceFolders(false);
            drive.requirePrivateSyncFolder(folders.system());
            return ProfileRevisions.seed(ProfileRevisions.cloud(drive,folders.system()),ws.root,archive,profile);
        },ignored->done.run(),ex->{showNotice("Профиль открыт. Не удалось подготовить облачную копию.");done.run();});
    }
    private void offerAcademy(){if(source!=null||loginPageVisible)return;if(confirm("Подключите учебный журнал","Для использования заданий, оценок, сроков сдачи и материалов преподавателей войдите с логином и паролем электронного журнала Академии ТОП. Подключить сейчас?"))login();}
    private Label cloudHint(String text){
        Label hint=label(text,"muted");hint.setWrapText(true);hint.setMinWidth(0);return hint;
    }
    private void refreshCloudLabels(){if(accountSettingsPane!=null)refreshAccountSettings();for(var p:cloudLabels.keySet()){CloudDrive drive=cloudDrives.get(p);var registration=CloudOAuth.Config.load(p,CloudOAuth.Purpose.DRIVE);boolean configured=registration.configured();boolean saved=store!=null&&!foreignComputer&&Files.isRegularFile(CloudProfiles.tokenFile(store.root,p),LinkOption.NOFOLLOW_LINKS);cloudLabels.get(p).setText(drive!=null?"Подключён":!configured?registration.configurationMessage():saved?"Сохранённая сессия    подключить":"Не подключён");}}
    private Node cloudSettings(){
        VBox v=new VBox(16);Label info=label("Вход в профиль и доступ к файлам - отдельные разрешения. Подключение диска не заменяет локальные данные.","muted");info.setWrapText(true);v.getChildren().add(info);
        v.getChildren().add(localizedButton("Управление аккаунтами",null,this::openProfileSettings));
        for(var p:CloudOAuth.Provider.values()){
            Label state=label("Не подключён","muted");cloudLabels.put(p,state);
            Button connect=localizedButton("Подключить диск",null,()->cloudConnect(p)),disconnect=localizedButton("Отключить диск",null,()->cloudDisconnect(p)),quota=localizedButton("Объём",null,()->cloudQuota(p));
            var disconnected=javafx.beans.binding.Bindings.createBooleanBinding(()->!state.getText().startsWith("Подключён"),state.textProperty());
            connect.setId("connect-drive-"+p.name());
            state.setWrapText(true);
            var missing=javafx.beans.binding.Bindings.createBooleanBinding(
                ()->!CloudOAuth.Config.load(p,CloudOAuth.Purpose.DRIVE).configured(),state.textProperty());
            connect.disableProperty().bind(disconnected.not().or(missing));disconnect.disableProperty().bind(disconnected);quota.disableProperty().bind(disconnected);
            VBox card=new VBox(10,row(ServiceMarks.mark(p,true,26),label(p.disk,"section-title")),state,new FlowPane(8,8,connect,disconnect,quota));
            connect.visibleProperty().bind(disconnected.and(missing.not()));connect.managedProperty().bind(connect.visibleProperty());
            for(Button b:List.of(disconnect,quota)){b.visibleProperty().bind(disconnected.not());b.managedProperty().bind(b.visibleProperty());}card.getStyleClass().add("account-card");
            VBox operations=new VBox(12,
                label("Файлы","section-title"),new FlowPane(8,8,localizedButton("Открыть в директориях","folder-open",()->openCloudExplorer(p))),
                label("Резервирование и профиль","section-title"),
                cloudHint("Резервная копия сохраняет данные профиля и, по выбору, рабочие файлы. При восстановлении Орбита создаст отдельную папку."),
                new FlowPane(8,8,localizedButton("Создать резервную копию",null,()->cloudBackupDialog(p)),localizedButton("Восстановить",null,()->cloudRestore(p)),localizedButton("Автоматическое резервирование",null,()->cloudAutoSettings(p))),
                cloudHint("История профиля хранит версии настроек, заметок и заданий на основном диске. Рабочие файлы в них не входят."),
                new FlowPane(8,8,localizedButton("Сохранить состояние профиля",null,()->publishCloudProfile(p)),localizedButton("История профиля",null,()->restoreCloudProfile(p))),
                label("Защищённый вход в Академию","section-title"),new FlowPane(8,8,localizedButton("Сохранить вход в Академию в облаке",null,()->savePortableAcademy(p)),localizedButton("Восстановить вход в Академию",null,()->restorePortableAcademy(p)),localizedButton("Удалить данные входа из облака",null,()->revokeCloudAcademy(p))),
                label("Синхронизация рабочих файлов","section-title"),workSyncControls(p));
            var details=new DisclosurePane("Файлы, резервные копии и синхронизация",operations,animations);
            details.visibleProperty().bind(disconnected.not());details.managedProperty().bind(details.visibleProperty());card.getChildren().add(details);v.getChildren().add(card);
        }
        refreshCloudLabels();return v;
    }
    private final Map<CloudOAuth.Provider,CloudExplorer> driveTabs=new EnumMap<>(CloudOAuth.Provider.class);
    private final List<Node> localViews=new ArrayList<>();
    private CloudOAuth.Provider selectedDrive;
    private void showDrive(CloudOAuth.Provider p){
        if(directoryPage==null)return;
        if(localViews.isEmpty()&&p!=null){
            var children=directoryPage.getChildren();
            int first=children.indexOf(fileNavigation);
            if(first<0)return;
            localViews.addAll(children.subList(first,children.size()));
        }
        selectedDrive=p;
        for(var view:localViews){view.setVisible(p==null);view.setManaged(p==null);}
        driveTabs.forEach((provider,view)->{view.setVisible(provider==p);view.setManaged(provider==p);});
        if(store!=null)updateTabBar();
    }
    private void closeDrive(CloudOAuth.Provider p){
        var view=driveTabs.remove(p);if(view==null)return;
        view.close();directoryPage.getChildren().remove(view);
        showDrive(selectedDrive==p?null:selectedDrive);
    }
    private void closeCloudTabs(){
        for(var p:List.copyOf(driveTabs.keySet()))closeDrive(p);
        localViews.clear();
    }
    private void openCloudExplorer(CloudOAuth.Provider p){
        var drive=cloudDrives.get(p);
        if(drive==null){showNotice("Сначала подключите диск в настройках");return;}
        show("Директории");
        var ws=store;
        if(!driveTabs.containsKey(p)){
            var view=new CloudExplorer(drive,stage,()->store==ws&&cloudDrives.get(p)==drive,this::error,()->new ArrayList<FileProvider>(cloudDrives.values()));
            view.configure(this::styleDialog,ws.root,path->previewPath(path,"",true));
            view.animations(animations);
            view.appearance(()->theme,()->colorIcons,()->animations.enabled(),()->tileScale);view.initialMode(tileMode);
            view.setId("cloud-"+p.name());view.setMinHeight(0);VBox.setVgrow(view,Priority.ALWAYS);
            showDrive(p);
            driveTabs.put(p,view);directoryPage.getChildren().add(view);
        }
        showDrive(p);
    }

    private String workSyncKey(CloudOAuth.Provider p){return "work.sync."+p.name()+"."+Disk.key(store.root.toString()).substring(0,20);}
    private Node workSyncControls(CloudOAuth.Provider p){
        Label info=label("Синхронизация рабочих файлов выключена","muted");info.setWrapText(true);workSyncLabels.put(p,info);
        CheckBox enable=new CheckBox("Автоматически синхронизировать файлы");enable.setSelected(store!=null&&prefs.getBoolean(workSyncKey(p),false));
        enable.setOnAction(e->{if(store==null||foreignComputer||extraWindow||busy||workSyncThread!=null){enable.setSelected(store!=null&&prefs.getBoolean(workSyncKey(p),false));return;}String key=workSyncKey(p);
            if(!enable.isSelected()){prefs.putBoolean(key,false);info.setText("Синхронизация приостановлена; файлы сохранены");return;}
            var drive=cloudDrives.get(p);if(drive==null){enable.setSelected(false);showNotice("Сначала подключите основной облачный диск");return;}
            if(!confirm("Синхронизация рабочих файлов","Рабочие файлы этого профиля будут передаваться на основной диск. Подключите тот же аккаунт на другом компьютере. Служебные каталоги, Git-проекты и известные файлы секретов исключены, но проверьте содержимое документов. При конфликте обе версии сохраняются. Удаления пока не передаются. Продолжить?")){enable.setSelected(false);return;}
            var ws=store;enable.setDisable(true);work("Подготовка синхронизации…",()->{verifiedPrimary(ws,drive);var folders=drive.workspaceFolders(false);String prior=prefs.get(key+".folder","");var entry=drive.find(folders.work(),WorkSync.FOLDER);if(entry.isEmpty()&&!prior.isBlank())throw new IOException("Папка синхронизации исчезла; проверьте корзину");var folder=entry.isPresent()?entry.get():drive.mkdir(folders.work(),WorkSync.FOLDER);if(!folder.folder()||!prior.isBlank()&&!prior.equals(folder.id()))throw new IOException("Папка синхронизации изменилась");drive.requirePrivateSyncFolder(folder.id());return folder.id();},id->{prefs.put(key+".folder",id);prefs.putBoolean(key,true);enable.setDisable(false);startWorkSync(p,true);},ex->{enable.setDisable(false);enable.setSelected(false);error(ex);});
        });
        return new VBox(6,enable,localizedButton("Синхронизировать сейчас", "refresh-cw",()->startWorkSync(p,true)),localizedButton("Облачные версии и конфликты","history",()->cloudWorkVersions(p)),info);
    }
    private record RestoredDrive(CloudDrive drive,TopAcademySource journal,boolean journalFailed){}
    private void restoreWorkSyncDrive(WorkspaceStore ws){
        if(closed||store!=ws||foreignComputer||extraWindow||profileInfo==null||profileInfo.primaryProvider().isBlank()||Boolean.getBoolean("jw.demo"))return;
        CloudOAuth.Provider p;
        try{p=CloudOAuth.Provider.valueOf(profileInfo.primaryProvider());}catch(IllegalArgumentException ex){return;}
        if(cloudDrives.containsKey(p)||!GitHubSessionStore.supported()||
           !Files.isRegularFile(CloudProfiles.tokenFile(ws.root,p),LinkOption.NOFOLLOW_LINKS))return;
        if(busy){
            PauseTransition retry=new PauseTransition(Duration.millis(400));
            retry.setOnFinished(e->restoreWorkSyncDrive(ws));
            retry.play();
            return;
        }
        var config=CloudOAuth.Config.load(p,CloudOAuth.Purpose.DRIVE);
        if(!config.configured())return;
        boolean restoreAcademy=source==null&&!AcademySessionStore.available(ws.root);
        work("Подключение основного диска…",()->{
            var token=CloudProfiles.load(ws.root,p,false);
            if(token==null)return null;
            var drive=new CloudDrive(config,token);
            var profile=verifiedPrimary(ws,drive);
            if(restoreAcademy)try{
                var folders=drive.existingWorkspaceFolders();
                if(folders.isPresent()){
                    String system=folders.get().system();
                    TopAcademySource journal=null;
                    try{journal=CloudAcademySession.restore(CloudAcademySession.cloud(drive,system),profile,ws.root,false);}
                    catch(TopAcademySource.AuthException expired){/* old device vault is optional */}
                    if(journal==null&&CloudAcademyCredentials.hasDeviceKey(ws.root))
                        journal=CloudAcademyCredentials.restore(CloudAcademyCredentials.cloud(drive,system),profile,ws.root,false);
                    return new RestoredDrive(drive,journal,journal==null);
                }
            }catch(Exception ignored){return new RestoredDrive(drive,null,true);}
            return new RestoredDrive(drive,null,false);
        },result->{
            if(result==null||store!=ws)return;
            cloudDrives.put(p,result.drive());
            if(result.journal()!=null)activateCloudAcademy(result.journal());
            if(result.journalFailed())showNotice("Диск подключён. Войти в Академию можно в настройках профиля.");
            refreshCloudLabels();
            if(prefs.getBoolean(workSyncKey(p),false))startWorkSync(p,false);
        },ex->showNotice("Не удалось подключить основной диск. Проверьте сеть и подключение в настройках."));
    }
    private void scheduleWorkSync(){if(extraWindow||Boolean.getBoolean("jw.demo"))return;if(workSyncTimer==null){workSyncTimer=new Timeline(new KeyFrame(Duration.minutes(2),e->{if(store!=null&&!foreignComputer&&profileInfo!=null&&!profileInfo.primaryProvider().isBlank())try{startWorkSync(CloudOAuth.Provider.valueOf(profileInfo.primaryProvider()),false);}catch(IllegalArgumentException ignored){}}));workSyncTimer.setCycleCount(Animation.INDEFINITE);workSyncTimer.play();}}
    private void startWorkSync(CloudOAuth.Provider p,boolean requested){
        if(store==null||extraWindow||foreignComputer||busy||workSyncThread!=null||DownloadCenter.INSTANCE.hasActive())return;
        String key=workSyncKey(p),folderId=prefs.get(key+".folder","");var drive=cloudDrives.get(p);if(!prefs.getBoolean(key,false)||folderId.isBlank()||drive==null){if(requested)showNotice("Включите синхронизацию и подключите основной диск");return;}
        var ws=store;var gate=mutationGate;Label info=workSyncLabels.get(p);if(info!=null)info.setText("Синхронизация…");
        workSyncThread=Thread.ofVirtual().unstarted(()->{try{WorkSync.Result result=verifiedWorkSync(ws,drive,folderId).sync(gate);
            Platform.runLater(()->{workSyncThread=null;if(closed||store!=ws)return;var label=workSyncLabels.get(p);if(label!=null)label.setText(result.toString());if(result.downloaded()>0){directoryIndex.clear();scan();scanSecond(false);}if(requested||!result.conflicts().isEmpty())showNotice(result+ (result.conflicts().isEmpty()?"":"; "+String.join(", ",result.conflicts().stream().limit(4).toList())));});
        }catch(Exception ex){Platform.runLater(()->{workSyncThread=null;if(closed||store!=ws)return;var label=workSyncLabels.get(p);String message="Синхронизация приостановлена: "+Objects.toString(ex.getMessage(),ex.getClass().getSimpleName());if(label!=null)label.setText(message);if(requested)error(ex);else System.err.println("Orbita: "+message);});}});workSyncThread.start();
    }
    private WorkSync verifiedWorkSync(WorkspaceStore ws,CloudDrive drive,String folderId)throws Exception{
        var profile=verifiedPrimary(ws,drive);var folders=drive.workspaceFolders(false);var folder=drive.find(folders.work(),WorkSync.FOLDER).orElseThrow(()->new IOException("Папка синхронизации исчезла"));if(!folder.folder()||!folder.id().equals(folderId))throw new IOException("Папка синхронизации изменилась");drive.requirePrivateSyncFolder(folderId);return new WorkSync(ws.root,profile.primaryProvider()+":"+profile.primaryId()+":"+folderId,ProfileRevisions.cloud(drive,folderId));
    }
    private void cloudWorkVersions(CloudOAuth.Provider p){
        if(store==null||busy||workSyncThread!=null)return;var drive=cloudDrives.get(p);String id=prefs.get(workSyncKey(p)+".folder","");if(drive==null||id.isBlank()){showNotice("Сначала подключите синхронизацию рабочих файлов");return;}var ws=store;
        work("Чтение облачной истории…",()->verifiedWorkSync(ws,drive,id).versions(),versions->{
            Dialog<ButtonType> d=new Dialog<>();styleDialog(d);d.setTitle("Облачные версии и конфликты");ListView<WorkSync.CloudVersion> list=new ListView<>();list.setPrefSize(650,320);list.setPlaceholder(new Label("Нет облачных версий"));TextField query=new TextField();query.setPromptText("Имя файла");list.getItems().setAll(versions);query.textProperty().addListener((o,a,b)->list.getItems().setAll(versions.stream().filter(v->v.revision().path().toLowerCase(Locale.ROOT).contains(b.toLowerCase(Locale.ROOT))).toList()));Label hint=label("Сохраните любую облачную версию отдельной копией. Для разрешения конфликта оставьте нужное содержимое в локальном файле и выберите «Принять локальный файл». Остальные версии останутся в облачной истории.","muted");hint.setWrapText(true);d.getDialogPane().setContent(new VBox(10,hint,query,list));ButtonType export=new ButtonType("Сохранить копию"),resolve=new ButtonType("Принять локальный файл");d.getDialogPane().getButtonTypes().addAll(export,resolve,ButtonType.CLOSE);d.getDialogPane().lookupButton(export).disableProperty().bind(list.getSelectionModel().selectedItemProperty().isNull());d.getDialogPane().lookupButton(resolve).setDisable(true);list.getSelectionModel().selectedItemProperty().addListener((o,a,b)->d.getDialogPane().lookupButton(resolve).setDisable(b==null||!b.conflict()));var action=d.showAndWait().orElse(ButtonType.CLOSE);var selected=list.getSelectionModel().getSelectedItem();if(selected==null||store!=ws)return;
            if(action==export){FileChooser chooser=new FileChooser();chooser.setTitle("Сохранить облачную версию");chooser.setInitialFileName(Path.of(selected.revision().path()).getFileName().toString());File file=pickFile(chooser,true);if(file!=null)work("Загрузка версии…",()->{verifiedWorkSync(ws,drive,id).export(selected.revision(),file.toPath());return null;},v->showNotice("Облачная версия сохранена"));}
            else if(action==resolve&&confirm("Принять локальный файл?","Текущее локальное содержимое станет новой общей версией. Предыдущие облачные версии останутся в истории.")){String path=selected.revision().path();Set<String> heads=versions.stream().filter(v->v.latest()&&v.revision().path().equals(path)).map(v->v.revision().id()).collect(java.util.stream.Collectors.toSet());work("Разрешение конфликта…",()->{verifiedWorkSync(ws,drive,id).acceptLocal(path,heads);return null;},v->showNotice("Создана согласованная версия"));}
        });
    }
    private void fileVersions(Path file){
        if(store==null||busy)return;var ws=store;work("История версий…",()->new VersionStore(ws.root).list(file),versions->{
            Dialog<ButtonType> d=new Dialog<>();styleDialog(d);d.setTitle("Версии - "+file.getFileName());ListView<VersionStore.Version> list=new ListView<>();list.getItems().setAll(versions);list.setPlaceholder(new Label("Версий пока нет"));list.setPrefSize(530,250);if(!versions.isEmpty())list.getSelectionModel().selectFirst();TextField description=new TextField();description.setPromptText("Описание новой версии");ButtonType save=new ButtonType("Сохранить версию"),restore=new ButtonType("Восстановить"),export=new ButtonType("Сохранить копию"),preview=new ButtonType("Просмотреть"),compare=new ButtonType("Сравнить"),pin=new ButtonType("Закрепить / открепить");Button pinControl=new Button("Закрепить / открепить");pinControl.disableProperty().bind(list.getSelectionModel().selectedItemProperty().isNull());pinControl.setOnAction(e->{d.setResult(pin);d.close();});ButtonType remove=new ButtonType("Удалить запись");Button removeControl=new Button("Удалить запись");removeControl.disableProperty().bind(javafx.beans.binding.Bindings.createBooleanBinding(()->{var v=list.getSelectionModel().getSelectedItem();return v==null||v.pinned()||versions.indexOf(v)<=0;},list.getSelectionModel().selectedItemProperty()));removeControl.setOnAction(e->{d.setResult(remove);d.close();});ButtonType usage=new ButtonType("Размер истории");Button usageControl=new Button("Размер истории");usageControl.setOnAction(e->{d.setResult(usage);d.close();});
            FlowPane commands=new FlowPane(8,8);
            for(var action:List.of(save,preview,restore,export,compare)){
                Button control=new Button(action.getText());
                control.setOnAction(e->{d.setResult(action);d.close();});
                if(action!=save)control.disableProperty().bind(list.getSelectionModel().selectedItemProperty().isNull()
                    .or(javafx.beans.binding.Bindings.createBooleanBinding(()->action==compare&&(versions.size()<2||!VersionDiff.supported(file)))));
                commands.getChildren().add(control);
            }
            list.setCellFactory(view->new ListCell<>(){
                protected void updateItem(VersionStore.Version v,boolean empty){
                    super.updateItem(v,empty);setText(null);setGraphic(null);if(empty||v==null)return;
                    Label title=new Label((v.pinned()?"★  ":"")+(v.description().isBlank()?"Версия файла":v.description()));
                    title.setWrapText(true);title.maxWidthProperty().bind(view.widthProperty().subtract(45));
                    setGraphic(new VBox(3,title,label(v.localDate()+"  ·  "+DownloadCenter.format(v.size()),"muted")));
                }
            });
            list.setMinWidth(0);VBox.setVgrow(list,Priority.ALWAYS);
            d.setResizable(true);d.getDialogPane().setPrefWidth(590);
            d.getDialogPane().setContent(new VBox(10,description,list,commands,new FlowPane(8,8,pinControl,removeControl,usageControl)));
            d.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
            var result=d.showAndWait().orElse(ButtonType.CLOSE);var selected=list.getSelectionModel().getSelectedItem();if(store!=ws)return;
            if(result==save){String text=description.getText();work("Сохранение версии…",()->new VersionStore(ws.root).save(file,text),v->showNotice("Версия сохранена"));}
            else if(result==restore&&selected!=null&&confirm("Восстановить версию?","Текущий файл будет сохранён в истории перед восстановлением."))work("Восстановление версии…",()->{new VersionStore(ws.root).restore(file,selected);return null;},v->{directoryIndex.clear();scan();showNotice("Версия восстановлена");});
            else if(result==export&&selected!=null){FileChooser chooser=new FileChooser();chooser.setTitle("Сохранить копию версии");chooser.setInitialFileName(file.getFileName().toString());File dest=pickFile(chooser,true);if(dest!=null)work("Сохранение копии…",()->{new VersionStore(ws.root).export(file,selected,dest.toPath());return null;},v->showNotice("Копия сохранена"));}
            else if(result==pin&&selected!=null)work("Закрепление версии…",()->new VersionStore(ws.root).pin(file,selected,!selected.pinned()),v->showNotice(v.pinned()?"Версия закреплена":"Версия откреплена"));
            else if(result==remove&&selected!=null&&confirm("Удалить запись истории?","Рабочий документ не изменится. Закреплённые версии сохраняются."))work("Удаление записи…",()->{new VersionStore(ws.root).remove(file,selected);return null;},v->showNotice("Запись удалена"));
            else if(result==usage)work("Подсчёт размера истории…",()->new VersionStore(ws.root).storageUsage(),size->showReadOnlyDiff("Хранилище версий","Используемые объекты: "+size.referencedObjects()+" ("+DownloadCenter.format(size.referencedBytes())+")\nБез ссылок в текущем индексе: "+size.unreferencedObjects()+" ("+DownloadCenter.format(size.reclaimableBytes())+")\nОбщие объекты учитываются один раз. Файлы не удалены."));
            else if(result==compare&&selected!=null){
                var candidates=versions.stream().filter(v->!v.equals(selected)).toList();
                if(!candidates.isEmpty()){
                    ChoiceDialog<VersionStore.Version> pick=new ChoiceDialog<>(candidates.getFirst(),candidates);styleDialog(pick);pick.setTitle("Сравнение версий");pick.setHeaderText("Выберите исходную версию");
                    pick.showAndWait().ifPresent(old->work("Сравнение версий…",()->new VersionStore(ws.root).compareText(file,old,selected),diff->showReadOnlyDiff("Сравнение - "+file.getFileName(),diff)));
                }
            }
            else if(result==preview&&selected!=null)work("Предпросмотр версии…",()->{if(selected.size()>DetachedPreview.LIMIT)throw new IOException("Сохраните копию для просмотра большого файла");Path dir=Files.createTempDirectory("orbita-version-");try{Path temp=dir.resolve("version");new VersionStore(ws.root).export(file,selected,temp);return DetachedPreview.read(file.getFileName().toString(),Files.readAllBytes(temp));}finally{PreviewProcess.removeTree(dir);}},data->{Dialog<ButtonType> view=new Dialog<>();styleDialog(view);view.setTitle("Версия - "+file.getFileName());Node n=DetachedPreview.view(data);view.getDialogPane().setContent(n);view.getDialogPane().setPrefSize(780,540);view.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);view.show();});
        });
    }
    private void showReadOnlyDiff(String title,String diff){
        Dialog<ButtonType> view=new Dialog<>();styleDialog(view);view.setTitle(title);view.setHeaderText(null);
        TextArea text=new TextArea(diff);text.setEditable(false);text.setWrapText(false);text.setStyle("-fx-font-family: monospace;");
        view.getDialogPane().setContent(text);view.getDialogPane().setPrefSize(780,540);view.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);view.show();
    }
    private record GitView(String branch,List<LocalGit.Change> changes,List<LocalGit.Commit> history,List<String> branches){}
    private void gitFolder(Path folder){
        if(store==null||busy)return;var ws=store;boolean init=!Files.exists(folder.resolve(".git"),LinkOption.NOFOLLOW_LINKS);if(init&&!confirm("Создать репозиторий Git?","Будет создан локальный репозиторий в этой папке. Файлы не отправляются в интернет. Эта папка исключается из синхронизации обычных документов."))return;
        work("Чтение Git…",()->{checked(ws,folder);if(FileOperations.protectedPath(ws.root,folder))throw new IOException("Выберите папку проекта");try(LocalGit git=init?LocalGit.init(folder):LocalGit.open(folder)){return new GitView(git.branch(),git.changes(),git.history(),git.branches());}},data->{
            Dialog<ButtonType> d=new Dialog<>();styleDialog(d);d.setTitle("Git - "+folder.getFileName());ListView<LocalGit.Change> changes=new ListView<>();changes.setPrefSize(530,180);changes.getItems().setAll(data.changes());changes.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);changes.setPlaceholder(new Label("Нет изменений"));ListView<LocalGit.Commit> history=new ListView<>();history.getItems().setAll(data.history());history.setPrefHeight(150);history.setPlaceholder(new Label("Нет коммитов"));TextField message=new TextField();message.setPromptText("Описание коммита");TextField author=new TextField(prefs.get("git.author","")),email=new TextField(prefs.get("git.email",""));author.setPromptText("Имя автора");email.setPromptText("Электронная почта автора");ComboBox<String> branch=new ComboBox<>();branch.getItems().setAll(data.branches());branch.setValue(data.branch());TextField newBranch=new TextField();newBranch.setPromptText("Новая ветка");ButtonType commit=new ButtonType("Создать коммит"),create=new ButtonType("Создать ветку"),checkout=new ButtonType("Переключить ветку"),diff=new ButtonType("Изменения коммита"),revert=new ButtonType("Отменить коммит");Button revertControl=new Button("Отменить последний коммит");revertControl.disableProperty().bind(history.getSelectionModel().selectedItemProperty().isNull());revertControl.setOnAction(e->{d.setResult(revert);d.close();});d.getDialogPane().setContent(new VBox(8,new Label("Текущая ветка: "+data.branch()),branch,newBranch,new Label("Выберите файлы для коммита (Ctrl/Shift)"),changes,message,author,email,new Label("История коммитов"),history,revertControl));ButtonType remote=new ButtonType("Удалённый Git");Button remoteControl=new Button("Удалённый Git");remoteControl.setOnAction(e->{d.setResult(remote);d.close();});((VBox)d.getDialogPane().getContent()).getChildren().add(remoteControl);d.getDialogPane().getButtonTypes().addAll(commit,create,checkout,diff,ButtonType.CLOSE);d.getDialogPane().lookupButton(diff).disableProperty().bind(history.getSelectionModel().selectedItemProperty().isNull());var result=d.showAndWait().orElse(ButtonType.CLOSE);if(store!=ws)return;
            if(result==commit){var selected=changes.getSelectionModel().getSelectedItems().stream().map(LocalGit.Change::path).toList();String msg=message.getText(),name=author.getText(),mail=email.getText();work("Создание коммита…",()->{try(LocalGit git=LocalGit.open(folder)){return git.commit(selected,msg,name,mail);}},c->{prefs.put("git.author",name);prefs.put("git.email",mail);showNotice("Коммит создан: "+c.id().substring(0,8));});}
            else if(result==remote)gitRemote(folder);
            else if(result==revert&&history.getSelectionModel().getSelectedItem()!=null&&confirm("Отменить коммит?","Будет создан новый коммит, отменяющий последний. История сохраняется.")){String id=history.getSelectionModel().getSelectedItem().id(),name=author.getText(),mail=email.getText();work("Отмена коммита…",()->{try(LocalGit git=LocalGit.open(folder)){return git.revertLast(id,name,mail);}},c->{directoryIndex.clear();scan();showNotice("Создан отменяющий коммит: "+c.id().substring(0,8));});}
            else if(result==diff&&history.getSelectionModel().getSelectedItem()!=null){String id=history.getSelectionModel().getSelectedItem().id();work("Чтение изменений коммита…",()->{try(LocalGit git=LocalGit.open(folder)){return git.commitDiff(id);}},patch->showReadOnlyDiff("Коммит "+id.substring(0,8),patch));}
            else if(result==create){String name=newBranch.getText();work("Создание ветки…",()->{try(LocalGit git=LocalGit.open(folder)){git.createBranch(name);return null;}},v->showNotice("Ветка создана"));}
            else if(result==checkout&&branch.getValue()!=null){String name=branch.getValue();work("Переключение ветки…",()->{try(LocalGit git=LocalGit.open(folder)){git.checkout(name);return null;}},v->{directoryIndex.clear();scan();showNotice("Ветка переключена");});}
        });
    }
    private void gitClone(Path parent){
        if(store==null||busy)return;var ws=store;
        Dialog<ButtonType> d=new Dialog<>();styleDialog(d);d.setTitle("Клонировать репозиторий");
        TextField address=new TextField(),branch=new TextField("main"),name=new TextField();
        address.setPromptText("HTTPS GitHub или путь к локальному bare Git");name.setPromptText("Имя новой папки");
        Label info=new Label("Новая папка внутри выбранного каталога. Существующие файлы не заменяются. Приватный GitHub, подмодули и символические ссылки пока недоступны.");info.setWrapText(true);
        d.getDialogPane().setContent(new VBox(10,new Label("Репозиторий"),address,new Label("Ветка"),branch,new Label("Новая папка"),name,info));
        d.getDialogPane().setPrefWidth(560);ButtonType clone=new ButtonType("Клонировать");d.getDialogPane().getButtonTypes().addAll(clone,ButtonType.CANCEL);
        if(d.showAndWait().orElse(ButtonType.CANCEL)!=clone||store!=ws)return;
        String folderName=name.getText().strip(),url=address.getText().strip(),ref=branch.getText().strip();
        if(!SyncPaths.allowed(folderName)||folderName.contains("/")){showNotice("Введите допустимое имя новой папки");return;}
        Path destination=parent.resolve(folderName);
        work("Clone…",()->{checked(ws,parent);if(FileOperations.protectedPath(ws.root,destination))throw new IOException("Служебный путь");LocalGit.cloneInto(url,ref,destination);return destination;},result->{directoryIndex.clear();scan();showNotice("Репозиторий клонирован");});
    }
    private void gitRemote(Path folder){
        if(store==null||busy)return;var ws=store;
        work("Чтение удалённых репозиториев…",()->{try(LocalGit git=LocalGit.open(folder)){return git.remotes();}},remotes->{
            if(store!=ws)return;
            if(remotes.isEmpty()){showNotice("Нет поддерживаемых remote: HTTPS GitHub или локальный bare Git. Настройте remote в существующем репозитории.");return;}
            Dialog<ButtonType> d=new Dialog<>();styleDialog(d);d.setTitle("Удалённый Git");
            ComboBox<LocalGit.Remote> remote=new ComboBox<>();remote.getItems().setAll(remotes);remote.getSelectionModel().selectFirst();remote.setMaxWidth(Double.MAX_VALUE);
            TextField branch=new TextField("main");branch.setPromptText("Имя ветки");
            Label explanation=new Label("Fetch обновляет только сведения об удалённой ветке. Pull допускает только fast-forward чистой локальной ветки. Push доступен для существующей ветки локального bare Git после проверки коммитов. Приватный GitHub и Push на GitHub пока недоступны.");explanation.setWrapText(true);
            d.getDialogPane().setContent(new VBox(10,new Label("Репозиторий"),remote,new Label("Ветка"),branch,explanation));
            d.getDialogPane().setPrefWidth(560);ButtonType fetch=new ButtonType("Fetch"),pull=new ButtonType("Pull"),push=new ButtonType("Push");d.getDialogPane().getButtonTypes().addAll(fetch,pull,push,ButtonType.CLOSE);
            var result=d.showAndWait().orElse(ButtonType.CLOSE);if(store!=ws||result==ButtonType.CLOSE)return;
            var target=remote.getValue();String name=branch.getText().strip();if(target==null||name.isBlank())return;
            if(result==push){
                work("Проверка исходящих коммитов…",()->{try(LocalGit git=LocalGit.open(folder)){return git.preparePush(target,name);}},plan->{
                    if(store!=ws)return;
                    Dialog<ButtonType> review=new Dialog<>();styleDialog(review);review.setTitle("Подтверждение Push");
                    Label location=new Label(plan.remote().url()+" / "+plan.branch());location.setWrapText(true);
                    TextArea contents=new TextArea(plan.commits().stream().map(c->c.id()+"  "+c.author()+"\\n"+c.message()).collect(java.util.stream.Collectors.joining("\\n\\n")));
                    contents.setEditable(false);contents.setWrapText(true);contents.setPrefRowCount(10);
                    Label note=new Label("Будут отправлены только указанные коммиты. Известные служебные пути проверены; содержимое файлов на секреты не проверяется. Принудительная перезапись запрещена.");note.setWrapText(true);
                    review.getDialogPane().setContent(new VBox(10,location,note,contents));review.getDialogPane().setPrefWidth(620);
                    ButtonType send=new ButtonType("Отправить коммиты");review.getDialogPane().getButtonTypes().addAll(send,ButtonType.CANCEL);
                    if(review.showAndWait().orElse(ButtonType.CANCEL)!=send||store!=ws)return;
                    work("Push…",()->{try(LocalGit git=LocalGit.open(folder)){return git.pushReviewed(plan);}},id->showNotice("Push подтверждён: "+id.substring(0,8)));
                });return;
            }
            if(result==pull&&!confirm("Обновить рабочую ветку?",target.url()+" / "+name+"\nТолько fast-forward без слияния и потери локальных изменений."))return;
            work(result==fetch?"Fetch…":"Pull…",()->{try(LocalGit git=LocalGit.open(folder)){return result==fetch?git.fetchBranch(target,name):git.pullFastForward(target,name);}},id->{if(result==pull){directoryIndex.clear();scan();}showNotice("Git: "+id.substring(0,8));});
        });
    }
    private void prepareCloudFolders(CloudOAuth.Provider p){var drive=cloudDrives.get(p);if(drive==null||busy){showNotice("Сначала подключите диск");return;}var ws=store;Path marker=ws.root.resolve(".journal/cloud-folders-"+p.name());if(!confirm("Хранение данных Орбиты","Будут созданы две папки: «"+CloudDrive.SYSTEM_NAME+"» и «"+CloudDrive.WORK_NAME+"». Не удаляйте системную папку, не изменяйте её содержимое и не предоставляйте к ней доступ другим людям. Удаление может привести к потере данных. Орбита не использует собственные серверы. После создания можно сохранить проверенную ревизию профиля. Продолжить?"))return;work("Подготовка облачных папок…",()->{boolean first=!Files.exists(marker,LinkOption.NOFOLLOW_LINKS);var folders=drive.workspaceFolders(first);drive.ensureInstructions(folders.system());Files.writeString(marker,folders.system()+"\n"+folders.work());return folders;},r->showNotice("Облачные папки готовы"));}
    private OrbitaProfile verifiedPrimary(WorkspaceStore ws,CloudDrive drive)throws Exception{
        OrbitaProfile profile=OrbitaProfile.open(ws.root);var identity=drive.identity();if(!profile.primaryProvider().equals(drive.config.provider().name())||!profile.primaryId().equals(identity.id()))throw new IOException("Выбранный диск не принадлежит основному аккаунту профиля");return profile;
    }
    private void savePortableAcademy(CloudOAuth.Provider p){
        if(store==null||busy||foreignComputer||!cloudDrives.containsKey(p))return;
        if(source==null){login();return;}
        WorkspaceStore ws=store;CloudDrive drive=cloudDrives.get(p);var journal=source;
        if(!confirm("Сохранить вход в Академию?","Логин, пароль и сессия Академии сохранятся в закрытой системной папке основного диска. Не предоставляйте доступ к ней другим людям."))return;
        savePortableAcademySession(ws,drive,journal);
    }
    private void savePortableAcademySession(WorkspaceStore ws,CloudDrive drive,TopAcademySource journal){
        var credentials=AcademySessionStore.active(journal);
        if(credentials==null){showNotice("Для включения автовхода введите логин и пароль Академии один раз.");login(false,true);return;}
        work("Сохранение входа…",()->{var profile=verifiedPrimary(ws,drive);var folders=drive.workspaceFolders(false);
            CloudAcademySession.save(CloudAcademySession.cloud(drive,folders.system()),profile,ws.root,journal.sessionToken(),credentials.username(),credentials.password());return null;
        },v->showNotice("Автовход в Академию включён"),ex->showNotice("Вход в Академию выполнен. Сохранить облачные данные входа не удалось."));
    }
    private void restorePortableAcademy(CloudOAuth.Provider p){
        if(store==null||busy||AcademyPoll.running(store.root)||!cloudDrives.containsKey(p))return;
        WorkspaceStore ws=store;CloudDrive drive=cloudDrives.get(p);boolean temporary=foreignComputer;
        work("Восстановление входа…",()->{var profile=verifiedPrimary(ws,drive);var folders=drive.workspaceFolders(false);
            return CloudAcademySession.restore(CloudAcademySession.cloud(drive,folders.system()),profile,ws.root,temporary);
        },src->{if(store!=ws)return;if(src==null)offerAcademy();else activateCloudAcademy(src);},
        ex->{if(store==ws&&ex instanceof TopAcademySource.AuthException)offerAcademy();else showNotice("Не удалось восстановить облачный вход. Проверьте подключение к диску.");});
    }
    private void activateCloudAcademy(TopAcademySource src){
        if(source!=null&&source!=src){AcademySessionStore.forget(source);source.disableReauthentication();}
        source=src;offlineProfile=false;academyLoginRequired=false;if(academyPollRetry!=null)academyPollRetry.stop();refreshCloudLabels();UiLanguage.display(account,profileInfo!=null&&!profileInfo.name().isBlank()?profileInfo.name():"Академия ТОП");fillSubjects();Platform.runLater(this::sync);
    }
    private void revokeCloudAcademy(CloudOAuth.Provider p){
        if(store==null||busy||!cloudDrives.containsKey(p)||!confirm("Удалить данные входа из облака","Удалить отдельный файл авторизации Академии на основном диске? Локальная сессия и рабочие файлы сохранятся. Если пароль ранее был скопирован, его следует сменить."))return;WorkspaceStore ws=store;CloudDrive drive=cloudDrives.get(p);work("Удаление облачной авторизации…",()->{verifiedPrimary(ws,drive);var folders=drive.workspaceFolders(false);CloudAcademySession.cloud(drive,folders.system()).delete();CloudAcademyCredentials.cloud(drive,folders.system()).delete();CloudAcademyCredentials.clearDeviceKey(ws.root);prefs.remove("academy.trusted."+OrbitaProfile.open(ws.root).id());return null;},v->showNotice("Облачное сохранение входа отключено"));
    }
    private void publishCloudProfile(CloudOAuth.Provider p){
        if(store==null||busy||foreignComputer||!cloudDrives.containsKey(p))return;WorkspaceStore ws=store;CloudDrive drive=cloudDrives.get(p);if(!confirm("Сохранить профиль","Настройки, заметки и служебные данные будут сохранены как новая версия в системной папке основного диска. Пароли и рабочие файлы в этот архив не включаются."))return;
        if(academic!=null)academic.flush();saveProfileSettings();var archive=archiveEngine();work("Сохранение профиля…",()->{var profile=verifiedPrimary(ws,drive);var folders=drive.workspaceFolders(false);return ProfileRevisions.publish(ProfileRevisions.cloud(drive,folders.system()),ws.root,archive,profile);},r->showNotice("Состояние профиля сохранено · "+r.id().substring(0,8)));
    }
    private void restoreCloudProfile(CloudOAuth.Provider p){
        if(store==null||busy||!cloudDrives.containsKey(p))return;WorkspaceStore ws=store;CloudDrive drive=cloudDrives.get(p);var archive=archiveEngine();
        work("Загрузка истории профиля…",()->{verifiedPrimary(ws,drive);var folders=drive.workspaceFolders(false);return ProfileRevisions.revisions(ProfileRevisions.cloud(drive,folders.system()));},revisions->{if(revisions.isEmpty()){showNotice("Нет сохранённых версий профиля");return;}var heads=ProfileRevisions.heads(revisions);ChoiceDialog<ProfileRevisions.Revision> choice=new ChoiceDialog<>(heads.getFirst(),heads);styleDialog(choice);choice.setTitle("Восстановление профиля");choice.setHeaderText(heads.size()>1?"Обнаружен конфликт. Выберите отдельную копию.":"Последняя версия профиля");var selected=choice.showAndWait();if(selected.isEmpty())return;DirectoryChooser chooser=new DirectoryChooser();chooser.setTitle("Куда сохранить отдельную копию профиля");File dest=pickDirectory(chooser);if(dest==null)return;Path target=dest.toPath().resolve("Орбита восстановленная "+UUID.randomUUID());work("Восстановление профиля…",()->{var identity=drive.identity();var folders=drive.workspaceFolders(false);ProfileRevisions.restore(ProfileRevisions.cloud(drive,folders.system()),selected.get(),target,archive,p,identity.id());return target;},path->showNotice("Восстановлена отдельная копия: "+path));});
    }
    private void prepareDrive(CloudDrive drive){
        try{drive.workspaceFolders(true);}
        catch(IOException ex){Platform.runLater(()->showNotice("Не удалось подготовить папки Орбиты. Проверьте доступ к диску и имена существующих папок."));}
    }
    private void cloudConnect(CloudOAuth.Provider provider){cloudConnect(provider,null);}
    private void cloudConnect(CloudOAuth.Provider provider,String expectedAccount){
        if(store==null||busy)return;if(!ensureRegistration(provider,CloudOAuth.Purpose.DRIVE))return;var config=CloudOAuth.Config.load(provider,CloudOAuth.Purpose.DRIVE);var ws=store;boolean temporary=foreignComputer;if(!confirm("Подключить "+provider.disk+"?",(expectedAccount==null?"":"В браузере выберите аккаунт, указанный в этой карточке. ")+
            "Орбита запросит доступ к файлам диска."+(temporary?" Подключение действует только до выхода.":" На диске будут подготовлены папки Орбиты.")))return;
        var oauthCancel=new java.util.concurrent.atomic.AtomicBoolean();
        work("Подключение диска…",()->{CloudOAuth.Token token=null;if(expectedAccount==null)try{token=CloudProfiles.load(ws.root,provider,temporary);}catch(Exception ignored){}if(token!=null&&token.expired())try{token=CloudOAuth.refresh(config,token);}catch(IOException e){token=null;}boolean cached=token!=null;
            if(!cached)token=CloudOAuth.authorize(config,this::openOAuthBrowser,oauthCancel::get);
            CloudOAuth.checkCancelled(oauthCancel::get);
            var drive=new CloudDrive(config,token);
            if(expectedAccount!=null&&!expectedAccount.equals(drive.identity().id()))
                throw new IOException("Выбран другой аккаунт. Диск не подключён. Повторите вход с аккаунтом из карточки.");
            CloudDrive.Quota quota;
            try{quota=drive.quota();}
            catch(CloudOAuth.HttpFailure denied){
                if(!cached||(denied.status!=401&&denied.status!=403))throw denied;
                token=CloudOAuth.authorize(config,this::openOAuthBrowser,oauthCancel::get);
                drive=new CloudDrive(config,token);
                if(expectedAccount!=null&&!expectedAccount.equals(drive.identity().id()))
                    throw new IOException("Выбран другой аккаунт. Диск не подключён.");
                quota=drive.quota();
            }
            CloudOAuth.checkCancelled(oauthCancel::get);
            prepareDrive(drive);
            CloudOAuth.checkCancelled(oauthCancel::get);Platform.runLater(()->noticeCancel.setVisible(false));try{CloudProfiles.save(ws.root,provider,token,temporary);}catch(Exception e){Platform.runLater(()->showNotice("Диск подключён на время сеанса: защищённое хранилище недоступно"));}return new AbstractMap.SimpleImmutableEntry<>(drive,quota);},r->{if(store!=ws)return;cloudDrives.put(provider,r.getKey());refreshCloudLabels();displayQuota(provider,r.getValue());
            if(source==null&&profileInfo!=null&&profileInfo.primaryProvider().equals(provider.name())&&
                expectedAccount!=null&&profileInfo.primaryId().equals(expectedAccount))restorePortableAcademy(provider);
            else startWorkSync(provider,false);},ex->{if(ex instanceof java.io.InterruptedIOException&&oauthCancel.get())showNotice("Авторизация отменена");else error(ex);});
        cancellation=oauthCancel;noticeCancel.setDisable(false);noticeCancel.setVisible(true);
    }
    private void displayQuota(CloudOAuth.Provider provider,CloudDrive.Quota quota){Label label=cloudLabels.get(provider);if(label!=null)label.setText("Подключён    "+formatSize(quota.used())+(quota.total()>0?" из "+formatSize(quota.total()):""));}
    private void cloudQuota(CloudOAuth.Provider p){CloudDrive d=cloudDrives.get(p);if(d==null){showNotice("Сначала подключите диск");return;}work("Проверка облака…",d::quota,q->displayQuota(p,q));}
    private void cloudDisconnect(CloudOAuth.Provider p){if(store==null||busy||workSyncThread!=null||DownloadCenter.INSTANCE.hasActive())return;if(driveTabs.containsKey(p)&&driveTabs.get(p).inProgress()){showNotice("Дождитесь окончания операции с диском");return;}if(!confirm("Отключить "+p.disk+"?","Локальные данные входа будут удалены. Файлы в облаке сохранятся. Разрешение приложения можно отозвать в настройках аккаунта сервиса."))return;var ws=store;work("Отключение диска…",()->{CloudProfiles.clear(ws.root,p);return null;},v->{closeDrive(p);cloudDrives.remove(p);refreshCloudLabels();});}
    private void cloudUpload(CloudOAuth.Provider p,List<Path> files){var drive=cloudDrives.get(p);if(drive==null||store==null||files.isEmpty())return;var ws=store;var paths=List.copyOf(files);if(!confirm("Выгрузить в "+p.disk+"?","Будет создано новых объектов: "+paths.size()+". Существующие облачные файлы не будут заменены."))return;
        for(Path path:paths)DownloadCenter.INSTANCE.submitTransfer(p.disk,path.getFileName().toString(),ws.root,()->{if(!path.toAbsolutePath().normalize().startsWith(ws.root)||path.startsWith(ws.root.resolve(".journal"))||path.equals(ws.root))throw new IOException("Недопустимый путь выгрузки");drive.upload(path);return null;},x->showNotice("Выгружено: "+path.getFileName()));show("Загрузки");
    }
    private String cloudAutoKey(CloudOAuth.Provider p){return "cloud.auto."+p.name()+"."+Disk.key(store.root.toString()).substring(0,12);}
    private void cloudAutoSettings(CloudOAuth.Provider p){if(store==null||foreignComputer)return;String key=cloudAutoKey(p);Dialog<ButtonType> d=new Dialog<>();styleDialog(d);d.setTitle("Автоматическое резервирование");CheckBox enabled=new CheckBox("Ежедневно, пока диск подключён");enabled.setSelected(prefs.getBoolean(key,false));CheckBox docs=new CheckBox("Включать рабочие файлы и материалы");docs.setSelected(prefs.getBoolean(key+".docs",false));d.getDialogPane().setContent(new VBox(10,enabled,docs));d.getDialogPane().getButtonTypes().addAll(ButtonType.OK,ButtonType.CANCEL);if(d.showAndWait().orElse(ButtonType.CANCEL)==ButtonType.OK){prefs.putBoolean(key,enabled.isSelected());prefs.putBoolean(key+".docs",docs.isSelected());}}
    private void automaticCloudBackup(){if(store==null||foreignComputer||busy||DownloadCenter.INSTANCE.hasActive())return;for(var p:cloudDrives.keySet()){String key=cloudAutoKey(p),last="cloud.last."+p.name()+"."+Disk.key(store.root.toString()).substring(0,12);if(prefs.getBoolean(key,false)&&!LocalDate.now().toString().equals(prefs.get(last,""))){queueCloudBackup(p,prefs.getBoolean(key+".docs",false),true);break;}}}
    private void cloudBackupDialog(CloudOAuth.Provider p){if(store==null||busy)return;if(!cloudDrives.containsKey(p)){showNotice("Сначала подключите диск");return;}Dialog<ButtonType> d=new Dialog<>();styleDialog(d);d.setTitle("Резервная копия    "+p.disk);CheckBox docs=new CheckBox("Мои работы и материалы преподавателей");docs.setSelected(true);Label hint=label("Заметки, настройки, темы и данные заданий включаются в проверяемый архив. Токены не выгружаются.","muted");hint.setWrapText(true);d.getDialogPane().setContent(new VBox(10,hint,docs));d.getDialogPane().getButtonTypes().addAll(ButtonType.OK,ButtonType.CANCEL);if(d.showAndWait().orElse(ButtonType.CANCEL)==ButtonType.OK)queueCloudBackup(p,docs.isSelected(),false);}
    private void queueCloudBackup(CloudOAuth.Provider p,boolean docs,boolean automatic){if(store==null||!cloudDrives.containsKey(p))return;if(automatic&&academic!=null&&!academic.readyForBackup())return;if(!automatic)saveProfileSettings();var ws=store;boolean persistSettings=automatic&&!extraWindow&&!Boolean.getBoolean("jw.demo")&&!skipProfileSettingsSave;var drive=cloudDrives.get(p);if(!automatic&&academic!=null)academic.flush();var archive=archiveEngine();DownloadCenter.INSTANCE.submitTransfer(p.disk,"Резервная копия",ws.root,()->{if(persistSettings)try{ProfilePreferences.save(ws.root,prefs);}catch(Exception e){System.err.println("Orbita: could not save profile preferences: "+e.getClass().getSimpleName());}Path temp=Files.createTempDirectory("orbita-cloud-");try{Path zip=temp.resolve("backup.zip");archive.create(zip,ws.root,docs);if(!archive.verify(zip))throw new IOException("Архив не подтверждён");drive.backup(zip);return null;}finally{PreviewProcess.removeTree(temp);}},x->{if(automatic)prefs.put("cloud.last."+p.name()+"."+Disk.key(ws.root.toString()).substring(0,12),LocalDate.now().toString());showNotice("Резервная копия выгружена");});}
    private void cloudRestore(CloudOAuth.Provider p){var drive=cloudDrives.get(p);if(store==null||busy||drive==null){showNotice("Сначала подключите диск");return;}var ws=store;work("Поиск резервных копий…",drive::backups,list->{if(list.isEmpty()){showNotice("Резервных копий нет");return;}ChoiceDialog<CloudDrive.Remote> d=new ChoiceDialog<>(list.getFirst(),list);styleDialog(d);d.setTitle("Резервные копии    "+p.disk);d.setHeaderText(null);d.setContentText("Выберите копию");var selected=d.showAndWait();if(selected.isEmpty())return;DirectoryChooser c=new DirectoryChooser();c.setTitle("Где создать отдельную папку с копией? Текущие файлы сохранятся");File f=pickDirectory(c);if(f==null)return;Path target=f.toPath().resolve("Orbita restored "+UUID.randomUUID());var archive=archiveEngine();DownloadCenter.INSTANCE.submitTransfer(p.disk,selected.get().name(),ws.root,()->{Path temp=Files.createTempDirectory("orbita-restore-");try{Path zip=temp.resolve("backup.zip");drive.download(selected.get(),zip);archive.restoreWorkspace(zip,target);archive.restoreAssets(zip);return target;}finally{PreviewProcess.removeTree(temp);}},x->showNotice("Восстановлено в "+target));show("Загрузки");});}
    private Node headingFontSetting(){ComboBox<String> c=new ComboBox<>();c.getItems().setAll("PT Sans","Tektur");c.setValue(prefs.get("headingFont","PT Sans"));c.setOnAction(e->{prefs.put("headingFont",c.getValue());applyHeadingFont(root);});return row(localizedLabel("Шрифт заголовков",null),c);}
    private void applyHeadingFont(Parent target){String prefix="data:text/css;base64,";Object old=target.getProperties().remove("pw.heading.css");if(old!=null)target.getStylesheets().remove(old);String family="Tektur".equals(prefs.get("headingFont","PT Sans"))?"Tektur":"PT Sans";String sheet=prefix+Base64.getEncoder().encodeToString((".brand,.heading,.section-title{-fx-font-family:'"+family+"';-fx-font-weight:bold;}").getBytes(java.nio.charset.StandardCharsets.UTF_8));target.getProperties().put("pw.heading.css",sheet);target.getStylesheets().add(sheet);}
    private void recycleBin(){if(!WindowsRecycleBin.supported())return;work("Проверка корзины…",WindowsRecycleBin::query,info->{Dialog<ButtonType> d=new Dialog<>();styleDialog(d);d.setTitle("Корзина Windows");Label warning=new Label("Объекты системной корзины всех доступных дисков. Очистка необратима.");warning.setWrapText(true);Button open=localizedButton("Открыть корзину","folder-open",()->{try{WindowsRecycleBin.open();}catch(IOException e){error(e);}});d.getDialogPane().setContent(new VBox(10,new Label(info.items()+" объектов    "+formatSize(info.bytes())),warning,open));ButtonType clear=new ButtonType("Очистить",ButtonBar.ButtonData.OK_DONE);d.getDialogPane().getButtonTypes().addAll(clear,ButtonType.CLOSE);d.getDialogPane().lookupButton(clear).setDisable(info.items()==0);if(d.showAndWait().orElse(ButtonType.CLOSE)==clear&&confirm("Очистить корзину Windows?","Будут необратимо удалены "+info.items()+" объектов ("+formatSize(info.bytes())+")."))work("Очистка корзины…",()->{WindowsRecycleBin.empty(info);return WindowsRecycleBin.query();},result->showNotice("Корзина Windows: "+result.items()+" объектов"));});}
    private Node storageSummary(){
        Label path=new Label(),space=new Label();path.setWrapText(true);space.getStyleClass().add("muted");ProgressBar bar=new ProgressBar();bar.setMaxWidth(Double.MAX_VALUE);VBox breakdown=new VBox(5);Label backups=new Label();backups.setWrapText(true);Label hint=new Label("Кэш миниатюр можно очищать без изменения рабочих документов.");hint.setWrapText(true);hint.getStyleClass().add("muted");
        Runnable refresh=()->{if(store==null){path.setText("Рабочая среда не открыта");return;}Path r=store.root;path.setText(r.toString());backups.setText(prefs.get(backupKey(),"Автоматическое резервирование не настроено"));Thread.ofVirtual().start(()->{try{FileStore fs=Files.getFileStore(r);long total=fs.getTotalSpace(),free=fs.getUsableSpace();long docs=0,meta=0;boolean limited=false;try(var stream=Files.walk(r)){var it=stream.iterator();int count=0;while(it.hasNext()){Path f=it.next();if(++count>100000){limited=true;break;}if(!Files.isRegularFile(f,LinkOption.NOFOLLOW_LINKS))continue;long n=Files.size(f);if(f.startsWith(r.resolve(".journal")))meta+=n;else docs+=n;}}long documentBytes=docs,metadataBytes=meta;boolean truncated=limited;Platform.runLater(()->{if(store==null||!store.root.equals(r))return;space.setText("Свободно: "+formatSize(free)+" из "+formatSize(total));bar.setProgress(total==0?0:1-free/(double)total);breakdown.getChildren().setAll(row(new Label("Рабочие файлы"),new Label(formatSize(documentBytes))),row(new Label("Служебные данные"),new Label(formatSize(metadataBytes))),new Label(truncated?"Показаны первые 100 000 записей":"Размер рассчитан локально"));});}catch(IOException ignored){Platform.runLater(()->space.setText("Не удалось рассчитать размер"));}});};Button update=localizedButton("Обновить","refresh-cw",refresh);VBox box=new VBox(8,localizedLabel("Рабочее пространство",null),path,bar,space,breakdown,localizedLabel("Резервные копии",null),backups,row(update,localizedButton("Открыть папку","folder-open",()->{if(store!=null)external(store.root);}),localizedButton("Очистить кэш миниатюр","trash-2",()->{filePresentation.clearCache();status.setText("Кэш миниатюр очищен");})),hint);if(WindowsRecycleBin.supported())box.getChildren().addAll(localizedLabel("Системное хранилище","section-title"),localizedButton("Корзина Windows","trash-2",this::recycleBin));CheckBox offer=new CheckBox("Предлагать очистку при выходе из аккаунта");Runnable updateOffer=()->{offer.setDisable(store==null||foreignComputer);offer.setSelected(foreignComputer||store==null||prefs.getBoolean("logout.offer."+Disk.key(store.root.toString()).substring(0,12),true));};offer.setOnAction(e->{if(store!=null&&!foreignComputer)prefs.putBoolean("logout.offer."+Disk.key(store.root.toString()).substring(0,12),offer.isSelected());});box.getChildren().add(offer);box.sceneProperty().addListener((o,a,b)->{if(b!=null){refresh.run();updateOffer.run();}});return box;}

    private void changeHistory(){if(store==null)return;Dialog<ButtonType> d=new Dialog<>();styleDialog(d);UiLanguage.title(d,"История изменений");ListView<String> list=new ListView<>(FXCollections.observableArrayList(ChangeJournal.read(store.root)));list.getStyleClass().add("zebra-list");list.setPlaceholder(localizedLabel("История пока пуста","muted"));list.setPrefSize(650,420);d.getDialogPane().setContent(list);d.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);d.show();}
    private void savePersonal(ComboBox<String> presets){
        ask("Название темы",theme.name()).ifPresent(n->{try{
            n=n.strip();if(themeRepository.all().containsKey(n)&&!confirm("Сохранить тему","Заменить сохранённую тему «"+n+"»?"))return;
            if(backgroundAppearance.editing())throw new IOException("Сначала завершите редактирование фона");Theme named=themeRepository.save(n,theme);themeRepository.saveBackground(n,backgroundAppearance.snapshot());apply(named);refreshPresets(presets);
        }catch(Exception e){error(e);}});
    }
    private void generatorDialog(ComboBox<String> presets){
        Dialog<ButtonType> d=new Dialog<>();styleDialog(d);UiLanguage.title(d,"Тема по цвету");Theme original=theme;
        ColorPicker seed=new ColorPicker(Color.web("#a3d65c"));seed.setId("generator-seed");
        ComboBox<String> mode=new ComboBox<>();mode.getItems().addAll("Тёмная","Светлая");mode.setValue(Theme.contrast("#ffffff",original.background())>Theme.contrast("#000000",original.background())?"Тёмная":"Светлая");UiLanguage.choices(mode,v->v);mode.setId("generator-mode");
        Slider intensity=new Slider(0,100,35);intensity.setId("generator-intensity");intensity.setShowTickLabels(true);intensity.setMajorTickUnit(25);
        Label amount=localizedLabel("35%","muted");CheckBox only=UiLanguage.localized(new CheckBox(),"Только акцент"), high=UiLanguage.localized(new CheckBox(),"Повышенный контраст (7:1)");only.setId("generator-accent-only");high.setId("generator-high-contrast");
        FlowPane samples=new FlowPane(6,8);List<Region> swatches=new ArrayList<>();List<Label> swatchValues=new ArrayList<>();String[] roles={"Фон","Панель","Элементы","Текст","Подпись","Акцент"};
        for(String role:roles){Region block=new Region();block.setMinSize(53,34);block.setPrefSize(65,34);swatches.add(block);Label hexValue=localizedLabel("","muted");hexValue.getStyleClass().add("palette-hex");swatchValues.add(hexValue);VBox cell=new VBox(5,block,label(role,"muted"),hexValue);cell.setAlignment(Pos.CENTER);samples.getChildren().add(cell);}
        Label info=localizedLabel("","muted");info.setWrapText(true);info.setId("generator-contrast");
        var selected=new java.util.concurrent.atomic.AtomicReference<Theme>();
        Runnable update=()->{try{
            Theme t=ThemeGenerator.generate(hex(seed.getValue()),"Тёмная".equals(mode.getValue()),(int)Math.round(intensity.getValue()),only.isSelected(),high.isSelected(),original.radius(),original.fontSize());
            selected.set(t);decorate(root,t);decorate(d.getDialogPane(),t);
            amount.setText(Math.round(intensity.getValue())+"%");String[] cols={t.background(),t.sidebar(),t.surface(),t.text(),t.muted(),t.accent()};
            for(int i=0;i<cols.length;i++){swatches.get(i).setStyle("-fx-background-color:"+cols[i]+";-fx-background-radius:6;-fx-border-radius:6;-fx-border-color:"+t.muted()+"33;");swatchValues.get(i).setText(cols[i].toUpperCase(Locale.ROOT));}
            double min=Double.POSITIVE_INFINITY;for(String fg:List.of(t.text(),t.muted(),t.accent()))for(String bg:List.of(t.background(),t.sidebar(),t.surface()))min=Math.min(min,Theme.contrast(fg,bg));
            info.setText(String.format(Locale.ROOT,"Минимальный контраст основных цветов: %.2f:1",min));
        }catch(Exception ex){selected.set(null);info.setText(ex.getMessage());}};
        seed.valueProperty().addListener((o,a,b)->update.run());mode.valueProperty().addListener((o,a,b)->update.run());intensity.valueProperty().addListener((o,a,b)->update.run());only.selectedProperty().addListener((o,a,b)->update.run());high.selectedProperty().addListener((o,a,b)->update.run());
        Button random=localizedButton("Случайный цвет",null,()->seed.setValue(Color.hsb(java.util.concurrent.ThreadLocalRandom.current().nextDouble(360),.65,.85)));
        FlowPane photoSwatches=new FlowPane(6,6);photoSwatches.setId("photo-palette-swatches");Label photoState=localizedLabel("","muted");photoState.setWrapText(true);var photoTask=new java.util.concurrent.atomic.AtomicReference<Thread>();var photoGeneration=new java.util.concurrent.atomic.AtomicLong();
        Button photo=localizedButton("Палитра по фотографии",null,()->{FileChooser chooser=new FileChooser();chooser.setTitle(UiLanguage.text("Палитра по фотографии"));chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("PNG, JPEG, GIF, BMP","*.png","*.jpg","*.jpeg","*.gif","*.bmp"));File f=chooser.showOpenDialog(d.getDialogPane().getScene().getWindow());if(f==null)return;Thread previous=photoTask.getAndSet(null);if(previous!=null)previous.interrupt();long token=photoGeneration.incrementAndGet();photoSwatches.getChildren().clear();UiLanguage.display(photoState,"Анализ фотографии…");photoTask.set(Thread.ofVirtual().start(()->{try{var colors=PhotoPalette.extract(f.toPath());Platform.runLater(()->{if(token!=photoGeneration.get()||!d.isShowing())return;photoTask.set(null);seed.setValue(Color.web(PhotoPalette.recommended(colors)));for(var swatch:colors){Button b=new Button(swatch.hex().toUpperCase(Locale.ROOT));b.setStyle("-fx-background-color:"+swatch.hex()+";-fx-text-fill:"+(Theme.contrast("#ffffff",swatch.hex())>Theme.contrast("#000000",swatch.hex())?"#ffffff":"#000000")+";");b.setTooltip(new Tooltip(String.format(Locale.ROOT,"%.0f%%",swatch.fraction()*100)));b.setOnAction(e->seed.setValue(Color.web(swatch.hex())));photoSwatches.getChildren().add(b);}UiLanguage.display(photoState,"Выберите цвет фотографии для оформления");});}catch(Exception ex){Platform.runLater(()->{if(token==photoGeneration.get()&&d.isShowing()){photoTask.set(null);photoState.setText(ex.getMessage());}});}}));});photo.setId("photo-palette-select");
        d.addEventHandler(DialogEvent.DIALOG_HIDDEN,e->{photoGeneration.incrementAndGet();Thread task=photoTask.getAndSet(null);if(task!=null)task.interrupt();});

        d.getDialogPane().setContent(new VBox(14,localizedLabel("Выберите исходный цвет — палитра применяется сразу.","muted"),row(localizedLabel("Цвет",null),seed,random),photo,photoSwatches,photoState,row(localizedLabel("Режим",null),mode),row(localizedLabel("Интенсивность",null),intensity,amount),only,high,samples,info));
        d.getDialogPane().getButtonTypes().addAll(ButtonType.OK,ButtonType.CANCEL);d.getDialogPane().lookupButton(ButtonType.OK).addEventFilter(javafx.event.ActionEvent.ACTION,e->{if(selected.get()==null)e.consume();});
        update.run();boolean accepted=false;try{accepted=d.showAndWait().orElse(ButtonType.CANCEL)==ButtonType.OK&&selected.get()!=null;}finally{if(!accepted)decorate(root,original);}
        if(accepted){apply(selected.get());refreshPresets(presets);}
    }
    private record MediaSource(Path path){}

    private void setFooter(boolean visible){if(footer==null)return;animations.visibility(footer,visible,200,7);}
    private void fadeIn(Node node){animations.enter(node,140,0,3);}
    private void showNotice(String message){if(message==null||message.isBlank())return;if(noticeUndo!=null)noticeUndo.setVisible(false);boolean ready=message.equals(UiLanguage.text("Готово"))||message.equals("Готово");if(!ready){notifications.add(message);if(notifications.size()>100)notifications.removeFirst();}if(busy){technicalWasBusy=true;technicalDisplay.setText(message);setFooter(true);statusTimer.stop();return;}if(technicalWasBusy){technicalWasBusy=false;statusTimer.stop();if(ready){setFooter(false);javafx.application.Platform.runLater(()->{if(!busy&&statusTimer.getStatus()!=Animation.Status.RUNNING)nextTechnical();});return;}}if(ready){if(statusTimer.getStatus()!=Animation.Status.RUNNING)nextTechnical();return;}if(statusTimer.getStatus()==Animation.Status.RUNNING){if(!message.equals(technicalDisplay.getText())&&!message.equals(technicalQueue.peekLast())){if(technicalQueue.size()>=100)technicalQueue.removeFirst();technicalQueue.addLast(message);}return;}displayTechnical(message);}
    private void displayTechnical(String message){technicalDisplay.setText(message);setFooter(true);statusTimer.playFromStart();}
    private void nextTechnical(){statusTimer.stop();if(noticeUndo!=null)noticeUndo.setVisible(false);if(technicalQueue.isEmpty())setFooter(false);else displayTechnical(technicalQueue.removeFirst());}
    private void notificationHistory(){Dialog<ButtonType> d=new Dialog<>();styleDialog(d);UiLanguage.title(d,"История уведомлений");ListView<String> list=new ListView<>(FXCollections.observableArrayList(notifications.reversed()));list.setPrefHeight(300);d.getDialogPane().setContent(list);d.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);d.show();}
    static String formatSize(long n){if(n<1024)return n+" Б";if(n<1024L*1024)return String.format(Locale.ROOT,"%.1f КБ",n/1024.);if(n<1024L*1024*1024)return String.format(Locale.ROOT,"%.1f МБ",n/1048576.);return String.format(Locale.ROOT,"%.1f ГБ",n/1073741824.);}
    private void clearSelection(){tileSelection.clear();files.getSelectionModel().clearSelection();selectionAnchor=null;syncTileSelection();}
    private void selectPath(Path p){if(tileMode){for(int i=0;i<visibleEntries.size();i++)if(visibleEntries.get(i).path().equals(p)){tiles.reveal(i);break;}selectTile(p,false,false);}else for(int i=0;i<files.getItems().size();i++)if(files.getItems().get(i).path().equals(p)){files.getSelectionModel().clearAndSelect(i);files.scrollTo(i);break;}}
    private void installMarquee(){
        for(var r:List.of(marquee,listMarquee)){r.setManaged(false);r.setVisible(false);r.setMouseTransparent(true);r.getStyleClass().add("marquee");}
        tileLayer.setFocusTraversable(true);listLayer.setFocusTraversable(true);
        tileLayer.addEventFilter(MouseEvent.MOUSE_PRESSED,e->{if(e.getButton()!=MouseButton.PRIMARY||!tileMode)return;Node n=e.getPickResult().getIntersectedNode();for(Node x=n;x!=null&&x!=tileLayer;x=x.getParent()){if(x instanceof ToggleButton||x instanceof ScrollBar||x.getStyleClass().contains("scroll-bar"))return;}startMarquee(e,false);});
        listLayer.addEventFilter(MouseEvent.MOUSE_PRESSED,e->{if(e.getButton()!=MouseButton.PRIMARY||tileMode)return;Node n=e.getPickResult().getIntersectedNode();for(Node x=n;x!=null&&x!=listLayer;x=x.getParent()){if(x instanceof ListCell<?> c&&!c.isEmpty()||x instanceof ScrollBar||x.getStyleClass().contains("scroll-bar"))return;}startMarquee(e,true);});
        for(StackPane layer:List.of(tileLayer,listLayer)){layer.addEventFilter(MouseEvent.MOUSE_DRAGGED,e->{if(!marqueeDragging)return;marqueePointer=new Point2D(e.getSceneX(),e.getSceneY());updateMarquee();e.consume();});layer.addEventFilter(MouseEvent.MOUSE_RELEASED,e->{if(marqueeDragging){finishMarquee();e.consume();}});}
        for(StackPane layer:List.of(tileLayer,listLayer))layer.sceneProperty().addListener((o,old,scene)->{if(scene==null&&marqueeDragging)finishMarquee();});
        marqueeScroll=new Timeline(new KeyFrame(Duration.millis(60),e->{
            if(!marqueeDragging||marqueePointer==null)return;
            StackPane layer=listMarqueeActive?listLayer:tileLayer;Point2D p=layer.sceneToLocal(marqueePointer);
            int direction=p.getY()<22?-1:p.getY()>layer.getHeight()-22?1:0;if(direction==0)return;
            if(listMarqueeActive){
                var flow=listFlow();if(flow==null||flow.scrollPixels(direction*20)==0)return;
            }else{
                double old=tileScroll.getVvalue();tileScroll.setVvalue(Math.clamp(old+direction*.035,0,1));if(old==tileScroll.getVvalue())return;
            }
            updateMarquee();
        }));marqueeScroll.setCycleCount(Animation.INDEFINITE);
        fileView.addEventFilter(ScrollEvent.SCROLL,e->{if(e.isControlDown()&&tileMode){tileScale=Math.max(.65,Math.min(1.5,tileScale+(e.getDeltaY()>0?.1:-.1)));prefs.putDouble("tileScale",tileScale);renderFiles(lastEntries);renderSecond();e.consume();}});
    }
    private javafx.scene.control.skin.VirtualFlow<?> listFlow(){
        Node node=files.lookup(".virtual-flow");
        return node instanceof javafx.scene.control.skin.VirtualFlow<?> flow?flow:null;
    }
    private void startMarquee(MouseEvent e,boolean list){
        listMarqueeActive=list;marqueePointer=new Point2D(e.getSceneX(),e.getSceneY());
        marqueeOrigin=list?listLayer.sceneToLocal(marqueePointer):tiles.sceneToLocal(marqueePointer);
        marqueeBase=Set.copyOf(chosen());marqueeToggle=e.isShortcutDown();if(!marqueeToggle&&!e.isShiftDown())marqueeBase=Set.of();
        // Freeze the selection bar's current layout while the marquee is active.
        // Its final visibility is applied only once the gesture ends.
        animations.reset(selectionBar);
        marqueeDragging=true;
        if(list){
            listMarqueeBase=marqueeToggle||e.isShiftDown()?Set.copyOf(files.getSelectionModel().getSelectedIndices()):Set.of();
            listMarqueeAnchor=-1;listMarqueeOffset=0;
            var flow=listFlow();
            if(flow!=null){
                var first=flow.getFirstVisibleCell();var last=flow.getLastVisibleCell();
                if(first!=null&&last!=null){
                    for(int i=first.getIndex();i<=last.getIndex();i++){
                        var cell=flow.getVisibleCell(i);if(cell==null||cell.isEmpty())continue;
                        Bounds bounds=listLayer.sceneToLocal(cell.localToScene(cell.getBoundsInLocal()));
                        listMarqueeAnchor=i;listMarqueeOffset=marqueeOrigin.getY()-bounds.getMinY();
                        if(marqueeOrigin.getY()<=bounds.getMaxY())break;
                    }
                }
            }
            applyListMarqueeSelection(listMarqueeBase);listLayer.requestFocus();
        }else{tileSelection.clear();tileSelection.addAll(marqueeBase);syncTileSelection();tileLayer.requestFocus();}
        marqueeScroll.play();e.consume();
    }
    private void finishMarquee(){
        if(!marqueeDragging)return;
        marqueeDragging=false;marquee.setVisible(false);listMarquee.setVisible(false);
        if(marqueeScroll!=null)marqueeScroll.stop();
        updateFileSummary();
        if(scanAgain){scanAgain=false;if(!closed&&page.equals("Директории"))scan(false);}
    }
    private void applyListMarqueeSelection(Set<Integer> next){
        var model=files.getSelectionModel();
        if(next.equals(new HashSet<>(model.getSelectedIndices())))return;
        listSelectionBatch=true;
        try{RangeSelection.applySelection(model,next);}
        finally{listSelectionBatch=false;}
        updateFileSummary();
    }
    private void updateMarquee(){
        StackPane layer=listMarqueeActive?listLayer:tileLayer;var rect=listMarqueeActive?listMarquee:marquee;
        Point2D localOrigin=listMarqueeActive?marqueeOrigin:layer.sceneToLocal(tiles.localToScene(marqueeOrigin));
        Point2D p=layer.sceneToLocal(marqueePointer);
        var flow=listMarqueeActive?listFlow():null;
        if(flow!=null&&listMarqueeAnchor>=0){
            var cell=flow.getVisibleCell(listMarqueeAnchor);
            if(cell!=null&&!cell.isEmpty()){
                Bounds bounds=layer.sceneToLocal(cell.localToScene(cell.getBoundsInLocal()));
                localOrigin=new Point2D(localOrigin.getX(),bounds.getMinY()+listMarqueeOffset);
            }else if(flow.getFirstVisibleCell()!=null){
                localOrigin=new Point2D(localOrigin.getX(),listMarqueeAnchor<flow.getFirstVisibleCell().getIndex()?-1:layer.getHeight()+1);
            }
        }
        double left=Math.min(p.getX(),localOrigin.getX()),top=Math.min(p.getY(),localOrigin.getY()),right=Math.max(p.getX(),localOrigin.getX()),bottom=Math.max(p.getY(),localOrigin.getY());
        double x=Math.clamp(left,0,layer.getWidth()),y=Math.clamp(top,0,layer.getHeight()),w=Math.max(0,Math.min(layer.getWidth(),right)-x),h=Math.max(0,Math.min(layer.getHeight(),bottom)-y);
        rect.setX(x);rect.setY(y);rect.setWidth(w);rect.setHeight(h);rect.setVisible(w>3||h>3);
        Bounds b=layer.localToScene(new BoundingBox(x,y,w,h));
        if(listMarqueeActive){
            LinkedHashSet<Integer> hit=new LinkedHashSet<>();
            if(flow!=null&&rect.isVisible()&&flow.getFirstVisibleCell()!=null&&flow.getLastVisibleCell()!=null){
                int first=flow.getFirstVisibleCell().getIndex(),last=flow.getLastVisibleCell().getIndex();
                for(int i=Math.max(0,first);i<=last&&i<files.getItems().size();i++){
                    var cell=flow.getVisibleCell(i);
                    if(cell!=null&&!cell.isEmpty()&&cell.isVisible()&&b.intersects(cell.localToScene(cell.getBoundsInLocal())))hit.add(i);
                }
                // The logical start remains anchored to the entry even when virtualization
                // recycles its cell. Include the rows crossed while auto-scrolling.
                if(!hit.isEmpty()&&listMarqueeAnchor>=0&&(listMarqueeAnchor<first||listMarqueeAnchor>last)){
                    int lo=Math.max(0,Math.min(listMarqueeAnchor,hit.getFirst()));
                    int hi=Math.min(files.getItems().size()-1,Math.max(listMarqueeAnchor,hit.getLast()));
                    for(int i=lo;i<=hi;i++)hit.add(i);
                }
            }
            Set<Integer> next=new LinkedHashSet<>(listMarqueeBase);
            for(int i:hit)if(!next.add(i)&&marqueeToggle)next.remove(i);
            applyListMarqueeSelection(next);
        }else{
            Set<Path> next=new LinkedHashSet<>(marqueeBase);
            Bounds contentBounds=tiles.sceneToLocal(layer.localToScene(new BoundingBox(left,top,Math.max(0,right-left),Math.max(0,bottom-top))));tiles.intersecting(contentBounds,i->{Path path=visibleEntries.get(i).path();if(marqueeToggle&&!next.add(path))next.remove(path);else if(!marqueeToggle)next.add(path);});
            if(!tileSelection.equals(next)){tileSelection.clear();tileSelection.addAll(next);syncTileSelection();}
        }
    }
    private String typeColor(FileEntry f){return FileGlyphs.color(fileIcon(f),theme);}
    private static String groupName(FileEntry f,String mode){return switch(Objects.toString(mode,"")){case "По типу"->f.folder()?"Папки":extension(f.path()).isEmpty()?"Без расширения":extension(f.path()).toUpperCase(Locale.ROOT);case "По дате"->java.time.Instant.ofEpochMilli(f.modified()).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString();case "По размеру"->f.folder()?"Папки":f.size()<1024?"До 1 КБ":f.size()<1048576?"До 1 МБ":"От 1 МБ";case "По имени"->f.name().substring(0,1).toUpperCase(Locale.ROOT);default->"Все";};}
    private void refreshGroups(){groupVisibility.getItems().clear();for(String g:lastEntries.stream().map(f->groupName(f,groupingMode.getValue())).distinct().toList()){CheckMenuItem m=new CheckMenuItem(g);m.setSelected(!collapsedGroups.contains(g));m.setOnAction(e->{if(m.isSelected())collapsedGroups.remove(g);else collapsedGroups.add(g);renderFiles(lastEntries);});groupVisibility.getItems().add(m);}}
    private static Comparator<FileEntry> groupComparator(String mode){return Comparator.comparing(f->switch(Objects.toString(mode,"")){case "По типу"->f.folder()?"0":f.sortExtension();case "По дате"->java.time.Instant.ofEpochMilli(f.modified()).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString();case "По размеру"->f.size()<1024?"0":f.size()<1048576?"1":"2";case "По имени"->f.name().substring(0,1).toLowerCase(Locale.ROOT);default->"";});}
    private MenuItem item(String name,String icon,Runnable action){MenuItem m=menu(name,action);if(icon!=null)m.setGraphic(Icons.icon(icon));return m;}
    private List<MenuItem> creationItems(){List<MenuItem> items=new ArrayList<>();for(var t:CreationTemplates.load(prefs))if(CreationTemplates.enabled(prefs,t))items.add(item(t.name(),t.icon(),()->createType(t)));items.add(new SeparatorMenuItem());items.add(localizedItem("Новый проект…","folder-plus",this::createProject));items.add(localizedItem("Другой файл…","file-plus",()->{if(current!=null)ask("Создать файл","Новый файл.txt").ifPresent(n->createAt(false,n,null));}));items.add(localizedItem("Из шаблона…","file-up",this::createFromTemplate));if(!userTemplates.isEmpty()){Menu saved=new Menu(UiLanguage.text("Мои шаблоны"),Icons.icon("file-text"));for(Path path:userTemplates){saved.getItems().add(menu(path.getFileName().toString(),()->createTemplate(path)));if(CreationTemplates.supportsVariables(path))saved.getItems().add(menu(path.getFileName().toString()+" — "+UiLanguage.text("С переменными…"),()->createWithVariables(path)));}items.add(saved);}items.add(localizedItem("Добавить шаблон…","folder-plus",this::addTemplate));items.add(localizedItem("Управление шаблонами",null,this::manageTemplates));items.add(localizedItem("Настроить меню","settings",this::configureCreation));return items;}
    private void createProject(){if(store==null||current==null||busy)return;ChoiceDialog<ProjectTemplates.Type> d=new ChoiceDialog<>(ProjectTemplates.Type.JAVA,List.of(ProjectTemplates.Type.values()));styleDialog(d);UiLanguage.title(d,"Новый проект");d.setHeaderText(UiLanguage.text("Выберите тип проекта"));var type=d.showAndWait().orElse(null);if(type==null)return;ask("Название проекта","Новый проект").ifPresent(name->{var ws=store;Path dir=current;work("Создание проекта…",()->{Path p=ProjectTemplates.create(ws.root,dir,name,type);operations.created(p);return p;},p->{fileSearch.clear();go(p);status.setText(UiLanguage.text("Проект создан: ")+p.getFileName());});});}
    private void loadTemplates(){if(store==null)return;var ws=store;userTemplates=List.of();Thread.ofVirtual().start(()->{try{List<Path> entries=UserTemplates.list(ws);Platform.runLater(()->{if(ws==store)userTemplates=entries;});}catch(IOException ignored){}});}
    private void addTemplate(){if(store==null||busy)return;ChoiceDialog<String> choice=new ChoiceDialog<>("Файл",List.of("Файл","Папка проекта"));styleDialog(choice);UiLanguage.title(choice,"Добавить шаблон");String kind=choice.showAndWait().orElse("");if(kind.isBlank())return;File input;if(kind.equals("Файл")){FileChooser c=new FileChooser();UiLanguage.title(c,"Выберите шаблон");input=pickFile(c,false);}else{DirectoryChooser c=new DirectoryChooser();UiLanguage.title(c,"Выберите папку проекта");input=pickDirectory(c);}if(input==null)return;var ws=store;work("Сохранение шаблона…",()->UserTemplates.add(ws,input.toPath()),p->{loadTemplates();status.setText(UiLanguage.text("Шаблон добавлен: ")+p.getFileName());});}
    private void createTemplate(Path input){if(store==null||current==null||busy)return;var ws=store;Path dir=current;work("Создание из шаблона…",()->{Path p=CreationTemplates.fromTemplate(ws.root,dir,input);operations.created(p);return p;},this::createdFile);}
    private void createWithVariables(Path input){if(store==null||current==null||busy)return;Dialog<ButtonType> d=new Dialog<>();styleDialog(d);UiLanguage.title(d,"Переменные шаблона");TextField project=new TextField(current.getFileName().toString()),author=new TextField(),subject=new TextField();TextField date=new TextField(java.time.LocalDate.now().toString());d.getDialogPane().setContent(new VBox(8,localizedLabel("Название проекта",null),project,localizedLabel("Автор",null),author,localizedLabel("Предмет",null),subject,localizedLabel("Дата",null),date,new Label("${project}, ${author}, ${subject}, ${date}")));d.getDialogPane().getButtonTypes().addAll(ButtonType.OK,ButtonType.CANCEL);if(d.showAndWait().orElse(ButtonType.CANCEL)!=ButtonType.OK)return;var vars=Map.of("project",project.getText(),"author",author.getText(),"subject",subject.getText(),"date",date.getText());var ws=store;Path dir=current;work("Создание из шаблона…",()->{Path p=CreationTemplates.fromTextTemplate(ws.root,dir,input,vars);operations.created(p);return p;},this::createdFile);}
    private void manageTemplates(){if(store==null||busy)return;ChoiceDialog<Path> d=new ChoiceDialog<>(userTemplates.isEmpty()?null:userTemplates.getFirst(),userTemplates);styleDialog(d);UiLanguage.title(d,"Убрать сохранённый шаблон");d.setHeaderText(UiLanguage.text("Исходный файл не изменится"));Path p=d.showAndWait().orElse(null);if(p==null||!confirm("Шаблоны","Убрать шаблон "+p.getFileName()+" из меню?"))return;var ws=store;work("Шаблоны…",()->{UserTemplates.remove(ws,p);return null;},v->loadTemplates());}
    private void configureCreation(){Dialog<ButtonType> d=new Dialog<>();styleDialog(d);UiLanguage.title(d,"Меню создания");var order=javafx.collections.FXCollections.observableArrayList(CreationTemplates.load(prefs));Set<CreationTemplates.Type> enabled=new HashSet<>();order.stream().filter(t->CreationTemplates.enabled(prefs,t)).forEach(enabled::add);ListView<CreationTemplates.Type> list=new ListView<>(order);list.setId("creation-order");list.setPrefHeight(420);list.setCellFactory(l->new ListCell<>(){private final Label grip=new Label("⠿");private final CheckBox check=new CheckBox();{grip.setStyle("-fx-font-size: 19px; -fx-text-fill: -jw-muted;");check.setOnAction(e->{if(getItem()!=null){if(check.isSelected())enabled.add(getItem());else enabled.remove(getItem());}});}
      @Override protected void updateItem(CreationTemplates.Type t,boolean empty){super.updateItem(t,empty);setStyle("");if(empty||t==null){setGraphic(null);setText(null);return;}check.setText(t.name()+(t.directory()?"":"."+t.ext()));check.setSelected(enabled.contains(t));setGraphic(row(grip,check,Icons.icon(t.icon())));}});final int[] dragRow={-1};
        java.util.function.Function<MouseEvent,ListCell<?>> rowAt=e->{for(Node n:list.lookupAll(".list-cell"))if(n instanceof ListCell<?> c&&!c.isEmpty()){var bounds=c.localToScreen(c.getBoundsInLocal());if(bounds!=null&&bounds.contains(e.getScreenX(),e.getScreenY()))return c;}return null;};
        list.addEventFilter(MouseEvent.MOUSE_PRESSED,e->{if(e.getButton()!=MouseButton.PRIMARY)return;for(Node n=e.getPickResult().getIntersectedNode();n!=null&&n!=list;n=n.getParent())if(n instanceof CheckBox)return;ListCell<?> c=rowAt.apply(e);if(c!=null){dragRow[0]=c.getIndex();list.getSelectionModel().select(c.getIndex());e.consume();}});
        list.addEventFilter(MouseEvent.MOUSE_DRAGGED,e->{if(dragRow[0]<0)return;ListCell<?> c=rowAt.apply(e);if(c!=null&&c.getIndex()!=dragRow[0]){int from=dragRow[0],to=c.getIndex();if(to>=0&&to<order.size()){var moved=order.remove(from);order.add(to,moved);dragRow[0]=to;list.getSelectionModel().select(to);animations.enter(c,120,0,from<to?-8:8);}}e.consume();});
        list.addEventFilter(MouseEvent.MOUSE_RELEASED,e->{if(dragRow[0]<0)return;int from=dragRow[0];dragRow[0]=-1;ListCell<?> c=rowAt.apply(e);if(c!=null&&from<order.size()){int to=c.getIndex();if(to>=0&&to<order.size()&&to!=from){var moved=order.remove(from);order.add(Math.min(to,order.size()),moved);list.getSelectionModel().select(moved);}}e.consume();});
        list.setOnKeyPressed(e->{if(e.isAltDown()&&(e.getCode()==KeyCode.UP||e.getCode()==KeyCode.DOWN)){int from=list.getSelectionModel().getSelectedIndex(),to=from+(e.getCode()==KeyCode.UP?-1:1);if(from>=0&&to>=0&&to<order.size()){Collections.swap(order,from,to);list.getSelectionModel().select(to);}e.consume();}});d.getDialogPane().setContent(new VBox(8,localizedLabel("Перетащите строку, чтобы изменить порядок","muted"),list));d.getDialogPane().getButtonTypes().addAll(ButtonType.OK,ButtonType.CANCEL);if(d.showAndWait().orElse(ButtonType.CANCEL)==ButtonType.OK)CreationTemplates.save(prefs,List.copyOf(order),enabled);}
    private void createType(CreationTemplates.Type type){if(current==null||busy)return;Path dir=current;var ws=store;work("Создание…",()->{Path p=CreationTemplates.create(ws.root,dir,type);operations.created(p);return p;},this::createdFile);}
    private void createFromTemplate(){if(current==null||busy)return;FileChooser chooser=new FileChooser();UiLanguage.title(chooser,"Выберите файл-шаблон");File template=pickFile(chooser,false);if(template==null)return;Path dir=current;var ws=store;work("Создание из шаблона…",()->{Path p=CreationTemplates.fromTemplate(ws.root,dir,template.toPath());operations.created(p);return p;},this::createdFile);}
    private Path renameAfterScan;private List<Path> tabRestoreSelection=List.of();
    private void createdFile(Path p){newFileRename=true;renameAfterScan=p;fileSearch.clear();status.setText(UiLanguage.text("Создано: ")+p.getFileName());scan();}
    private void beginInlineRename(Path p){if(p!=null)beginInlineRename(p,p.getFileName().toString(),null);}
    private void beginInlineRename(Path p,String initial,Homework task){if(p==null||busy||protectedFolder(p))return;selectPath(p);pendingRename=p;boolean openAfter=newFileRename;newFileRename=false;TextArea input=new TextArea(initial);input.setId("inline-file-name");input.setWrapText(true);input.setPrefRowCount(2);input.setMinHeight(42);input.setPrefHeight(53);input.setMaxHeight(80);input.setTextFormatter(new TextFormatter<String>(c->c.getText().contains("\n")||c.getText().contains("\r")?null:c));input.getStyleClass().add("inline-rename");
        // Restore the original tile before refreshing so the virtual grid can reuse live nodes.
        Runnable restore;
        if(tileMode){for(int i=0;i<visibleEntries.size();i++)if(p.equals(visibleEntries.get(i).path())){tiles.pin(i);break;}ToggleButton tile=(ToggleButton)tiles.getChildren().stream().filter(n->p.equals(n.getUserData())).findFirst().orElse(null);if(tile==null){pendingRename=null;return;}VBox graphic=(VBox)tile.getGraphic();boolean transparent=graphic.isMouseTransparent();graphic.setMouseTransparent(false);input.setMaxWidth(Math.max(80,tile.getWidth()-18));Node original=graphic.getChildren().set(1,input);
            restore=()->{
                if(graphic.getChildren().size()>1&&graphic.getChildren().get(1)==input)
                    graphic.getChildren().set(1,original);
                graphic.setMouseTransparent(transparent);
                tiles.unpin();
            };
        }
        else{files.applyCss();files.layout();ListCell<?> cell=(ListCell<?>)files.lookupAll(".list-cell").stream().filter(n->n instanceof ListCell<?> c&&c.getItem() instanceof FileEntry f&&p.equals(f.path())).findFirst().orElse(null);if(cell==null){pendingRename=null;return;}cell.setText(null);cell.setGraphic(input);cell.setPrefHeight(60);restore=()->renderFiles(lastEntries);}
        Runnable commit=()->{if(!p.equals(pendingRename))return;String name=input.getText();if(name.isBlank())return;pendingRename=null;commitInline=null;inlineInput=null;restore.run();var ws=store;work("Переименование…",()->{Path from=checked(ws,p),to=from.resolveSibling(WorkspaceRules.safeName(name));if(!from.equals(to)){Files.move(from,to);ws.moved(from,to,task);operations.moved(from,to);}else if(task!=null)ws.bind(to,task);return to;},to->{if(!p.equals(to))sound(NotificationSounds.Event.RENAME);lastEntries=List.of();tabRestoreSelection=List.of(to);scan();if(openAfter&&prefs.getBoolean("openCreated",false)&&!Files.isDirectory(to))openPath(to);});};
        input.addEventFilter(KeyEvent.KEY_PRESSED,e->{
            if((e.getCode()==KeyCode.BACK_SPACE||e.getCode()==KeyCode.DELETE)&&input.getSelection().getLength()>0&&!e.isShortcutDown()){
                input.replaceSelection("");e.consume();return;
            }
            if(e.getCode()==KeyCode.ENTER){commit.run();e.consume();}else if(e.getCode()==KeyCode.ESCAPE){pendingRename=null;commitInline=null;inlineInput=null;restore.run();e.consume();}});inlineInput=input;commitInline=commit;Platform.runLater(()->{input.requestFocus();int dot=initial.lastIndexOf('.');if(dot>0&&!Files.isDirectory(p))input.selectRange(0,dot);else input.selectAll();});}
    private void showContext(double x,double y){if(context!=null)context.hide();context=new AnimatedContextMenu();context.setAutoHide(true);context.setConsumeAutoHidingEvents(false);context.setStyle(theme.css());context.getScene().getRoot().setStyle(theme.css());context.getScene().getStylesheets().setAll(root.getStylesheets());context.getStyleClass().add("jw-context");List<Path> sel=chosen();boolean empty=sel.isEmpty(),single=sel.size()==1;Path p=single?sel.getFirst():null;
        if(empty){Menu create=new Menu(UiLanguage.text("Создать"),Icons.icon("plus"));create.getItems().setAll(creationItems());context.getItems().addAll(create,localizedItem("Вставить","clipboard",this::paste),importMenu(),localizedItem("Папка по заданию","folder",this::createBoundFolder),localizedItem("Обновить","refresh-cw",this::scan));Menu sorting=UiLanguage.localized(new Menu(),"Сортировка");for(String value:fileSort.getItems())sorting.getItems().add(menu(value,()->fileSort.setValue(value)));context.getItems().add(sorting);context.getItems().stream().filter(m->UiLanguage.text("Вставить").equals(m.getText())).forEach(m->m.setDisable(!SystemClipboard.hasFiles()));}
        else{HBox actions=new HBox(5);for(Button b:List.of(localizedButton("","scissors",()->{context.hide();clip(true);}),localizedButton("","copy",()->{context.hide();clip(false);}),localizedButton("","clipboard",()->{context.hide();paste();}),localizedButton("","pencil",()->{context.hide();renameFile(false);}),localizedButton("В корзину","trash-2",()->{context.hide();trash();}))){b.setAccessibleText(switch(b.getGraphic()==null?"trash":actions.getChildren().size()+""){case "0"->"Вырезать";case "1"->"Копировать";case "2"->"Вставить";case "3"->"Переименовать";default->"В корзину";});b.setTooltip(new Tooltip(b.getAccessibleText()));actions.getChildren().add(b);}actions.getChildren().get(2).setDisable(!SystemClipboard.hasFiles());actions.getChildren().get(3).setDisable(!single);CustomMenuItem quick=new CustomMenuItem(actions,false);context.getItems().addAll(quick,new SeparatorMenuItem());if(single){context.getItems().addAll(Files.isDirectory(p,LinkOption.NOFOLLOW_LINKS)?openFolderMenu(p):localizedItem("Открыть", "folder-open",this::open),localizedItem("Быстрый просмотр    Space","eye",this::previewFile),localizedItem("Переименовать по заданию…","pencil",()->renameFile(true)));if(!Files.isDirectory(p,LinkOption.NOFOLLOW_LINKS))context.getItems().add(localizedItem("Открыть во внешней программе","external-link",()->external(p)));if(EditorFiles.editable(p))context.getItems().add(localizedItem("Открыть в редакторе Орбиты","file-code",()->edit(p)));context.getItems().add(item(store.marksForDisplay("pin").containsKey(p)?"Открепить":"Закрепить","pin",()->togglePin(p)));if(extension(p).equalsIgnoreCase(".zip"))context.getItems().add(localizedItem("Распаковать ZIP","archive",()->unpack(p)));}context.getItems().add(localizedItem("Создать ZIP","archive",this::archive));Menu tags=new Menu(UiLanguage.text("Цветная метка"),Icons.icon("tag"));for(String name:availableTags()){MenuItem m=menu(tagName(name),()->tagSelected(name));String color=tagColor(name);m.setGraphic(color==null?Icons.icon("x",12):new javafx.scene.shape.Circle(6,Color.web(color)));tags.getItems().add(m);}tags.getItems().add(localizedMenu("Своя метка…",this::customTag));context.getItems().addAll(tags,localizedItem("Копировать путь","copy",()->{ClipboardContent c=new ClipboardContent();c.putString(String.join("\n",sel.stream().map(Path::toString).toList()));Clipboard.getSystemClipboard().setContent(c);clipboardHistory.addText(c.getString());UiLanguage.display(status,"Путь скопирован");}),new SeparatorMenuItem(),localizedItem("Свойства    Alt+Enter","info",this::properties));}if(!empty&&!cloudDrives.isEmpty()){Menu cloud=new Menu("Выгрузить в облако");for(var provider:cloudDrives.keySet())cloud.getItems().add(menu(provider.disk,()->cloudUpload(provider,sel)));context.getItems().add(cloud);}if(single&&p!=null){if(Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS))context.getItems().add(localizedItem("История версий","history",()->fileVersions(p)));if(Files.isDirectory(p,LinkOption.NOFOLLOW_LINKS)){context.getItems().add(localizedItem("Git - коммиты и ветки","github",()->gitFolder(p)));if(!Files.exists(p.resolve(".git"),LinkOption.NOFOLLOW_LINKS))context.getItems().add(localizedItem("Git - клонировать сюда","github",()->gitClone(p)));}}context.show(fileView,x,y);if(context.getSkin()!=null)context.getSkin().getNode().setOpacity(1);}
    private Menu openFolderMenu(Path p){Menu m=new Menu(UiLanguage.text("Открыть"),Icons.icon("folder-open"));m.getItems().addAll(localizedItem("В текущей вкладке","folder-open",()->openPath(p)),localizedItem("В новой вкладке","folder",()->newTab(p)),localizedItem("В новом окне","external-link",()->newWindow(p)),localizedItem("Во внешней программе","external-link",()->external(p)));Platform.runLater(()->{Node n=m.getStyleableNode();if(n!=null)n.addEventFilter(MouseEvent.MOUSE_RELEASED,e->{if(e.getButton()==MouseButton.PRIMARY){context.hide();openPath(p);e.consume();}});});return m;}
    private void unpack(Path p){if(busy)return;var ws=store;work("Распаковка…",()->{Path dst=SafeArchive.unpack(ws.root,p);operations.created(dst);return dst;},dst->{status.setText(UiLanguage.text("Распаковано: ")+dst.getFileName());sound(NotificationSounds.Event.EXTRACT);scan();});}
    private void undo(boolean redo){if(busy||store==null)return;if(!(redo?operations.canRedo():operations.canUndo())){UiLanguage.display(status,"Нет операций");return;}var ws=store;work(redo?"Повтор…":"Отмена…",()->{if(redo)operations.redo(ws);else operations.undo(ws);return null;},v->{status.setText(redo?"Операция повторена":"Операция отменена");sound(NotificationSounds.Event.UNDO);updatePins();scan();});}
    private void properties(){if(chosen().isEmpty())return;List<Path> sel=chosen();var ws=store;if(WindowsProperties.supported()){if(sel.size()!=1){UiLanguage.display(status,"Выберите один элемент для системных свойств");return;}work("Свойства Windows…",()->{WindowsProperties.open(checked(ws,sel.getFirst()));return null;},v->{});return;}work("Свойства…",()->{StringBuilder out=new StringBuilder();for(Path p:sel){Path x=checked(ws,p);out.append(x.getFileName()).append("\n").append(x).append("\nРазмер: ").append(Files.isDirectory(x)?"Папка":formatSize(Files.size(x))).append("\nИзменён: ").append(Files.getLastModifiedTime(x)).append("\n\n");}return out.toString();},text->{Dialog<ButtonType> d=new Dialog<>();styleDialog(d);UiLanguage.title(d,"Свойства");TextArea area=new TextArea(text);area.setEditable(false);area.setWrapText(true);d.getDialogPane().setContent(area);d.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);d.show();});}
    private void togglePin(Path p){if(store==null||busy)return;var ws=store;work("Закрепление…",()->{ws.mark("pin",p,ws.marks("pin").containsKey(p)?null:Long.toString(System.currentTimeMillis()));return null;},v->updatePins());}
    private static final DataFormat PIN_ORDER=new DataFormat("application/x-jw-pin-order");
    private void dropPin(Path source,Path target,boolean after){if(store==null||busy||source.equals(target))return;var ws=store;List<Path> ordered=new ArrayList<>(ws.marksForDisplay("pin").entrySet().stream().sorted(Map.Entry.comparingByValue()).map(Map.Entry::getKey).toList());if(!ordered.remove(source))return;int i=ordered.indexOf(target);if(i<0)return;ordered.add(i+(after?1:0),source);work("Порядок закреплённых…",()->{ws.reorderPins(ordered);return null;},v->updatePins());}
    private void pinDrag(Button b,Path p){b.setOnDragDetected(e->{if(busy)return;Dragboard db=b.startDragAndDrop(TransferMode.MOVE);ClipboardContent content=new ClipboardContent();content.put(PIN_ORDER,p.toString());db.setContent(content);db.setDragView(b.snapshot(null,null));b.setOpacity(.55);e.consume();});b.addEventHandler(DragEvent.DRAG_OVER,e->{if(e.getDragboard().hasContent(PIN_ORDER)){e.acceptTransferModes(TransferMode.MOVE);b.setTranslateY(e.getY()<b.getHeight()/2?3:-3);e.consume();}});b.addEventHandler(DragEvent.DRAG_EXITED,e->b.setTranslateY(0));b.addEventHandler(DragEvent.DRAG_DROPPED,e->{if(e.getDragboard().hasContent(PIN_ORDER)){b.setTranslateY(0);dropPin(Path.of(e.getDragboard().getContent(PIN_ORDER).toString()),p,e.getY()>=b.getHeight()/2);e.setDropCompleted(true);e.consume();}});b.setOnDragDone(e->{b.setOpacity(1);b.setTranslateY(0);});}
    private void movePin(Path path,int delta){if(store==null||busy)return;var ws=store;List<Path> ordered=new ArrayList<>(ws.marksForDisplay("pin").entrySet().stream().sorted(Map.Entry.comparingByValue()).map(Map.Entry::getKey).toList());int at=ordered.indexOf(path),to=at+delta;if(at<0||to<0||to>=ordered.size())return;Collections.swap(ordered,at,to);work("Порядок закреплённых…",()->{ws.reorderPins(ordered);return null;},v->updatePins());}
    private void updatePins(){pinsBox.getChildren().clear();if(store==null)return;store.marksForDisplay("pin").entrySet().stream().sorted(Map.Entry.comparingByValue()).limit(12).forEach(e->{Path p=e.getKey();Button b=button(p.getFileName().toString(),Files.isDirectory(p)?"folder":"file",()->{if(Files.isDirectory(p)){go(p);show("Директории");}else openPath(p);});b.setText(p.getFileName().toString());b.setMaxWidth(Double.MAX_VALUE);b.setTooltip(new Tooltip(p.toString()));if(Files.isDirectory(p))spring(b,()->p,()->{go(p);show("Директории");});ContextMenu pinMenu=new AnimatedContextMenu(localizedItem("Открыть","folder-open",()->{if(Files.isDirectory(p)){go(p);show("Директории");}else openPath(p);}),localizedItem("Перейти к расположению","folder",()->{fileSearch.clear();go(p.getParent());tabRestoreSelection=List.of(p);show("Директории");if(lastEntries.stream().anyMatch(f->f.path().equals(p)))selectPath(p);}),localizedItem("Быстрый просмотр","eye",()->previewPath(p)),localizedItem("Копировать путь","copy",()->{ClipboardContent c=new ClipboardContent();c.putString(p.toString());Clipboard.getSystemClipboard().setContent(c);}),localizedItem("Переместить выше","arrow-up",()->movePin(p,-1)),localizedItem("Переместить ниже","arrow-down",()->movePin(p,1)),new SeparatorMenuItem(),localizedItem("Открепить","pin",()->togglePin(p)));pinMenu.setOnShowing(x->{pinMenu.setStyle(theme.css());pinMenu.getScene().getRoot().setStyle(theme.css());});b.setContextMenu(pinMenu);pinDrag(b,p);pinsBox.getChildren().add(b);});}
    private void remember(Path p){if(store==null||Files.isDirectory(p))return;var ws=store;Thread.ofVirtual().start(()->{try{ws.mark("recent",p,Long.toString(System.currentTimeMillis()));Platform.runLater(()->{if(store==ws&&page.equals("Недавние"))refreshRecent();});}catch(IOException ignored){}});}
    private void recentDialog(){show("Недавние");} private static String tagName(String tag){return tag.startsWith("custom:")&&tag.length()>15?tag.substring(15):tag;}
    private void customTag(){List<Path> selection=List.copyOf(chosen());if(selection.isEmpty())return;Dialog<ButtonType> d=new Dialog<>();styleDialog(d);UiLanguage.title(d,"Своя цветная метка");TextField name=new TextField();UiLanguage.prompt(name,"Название");ColorPicker color=new ColorPicker(Color.web(theme.accent()));d.getDialogPane().setContent(new VBox(10,name,color));d.getDialogPane().getButtonTypes().addAll(ButtonType.OK,ButtonType.CANCEL);if(d.showAndWait().orElse(ButtonType.CANCEL)==ButtonType.OK&&!name.getText().isBlank())tagPaths(selection,"custom:"+hex(color.getValue())+":"+name.getText().strip().substring(0,Math.min(60,name.getText().strip().length())));}
    private void tagSelected(String tag){tagPaths(List.copyOf(chosen()),tag);}
    private void tagPaths(List<Path> sel,String tag){if(busy||store==null||sel.isEmpty())return;var ws=store;work("Метки…",()->{for(Path p:sel)ws.mark("tag",p,tag.equals("Без метки")?null:tag);return null;},v->{refreshTagFilters();renderFiles(lastEntries);renderSecond();});}
    private void saveActiveTab(){if(directoryTabs.isEmpty()||current==null)return;DirectoryTab t=directoryTabs.get(activeTab);t.path=current;t.query=fileSearch.getText();t.selection=chosen();t.back.clear();t.back.addAll(back);t.forward.clear();t.forward.addAll(forward);}
    private void saveTabs(){if(store==null||restoringTabs||switchingTab)return;saveActiveTab();persistTabs();}
    private static final com.fasterxml.jackson.databind.ObjectMapper TAB_JSON=new com.fasterxml.jackson.databind.ObjectMapper();
    private void persistTabs(){if(store==null||extraWindow)return;try{var json=TAB_JSON;String key=Disk.key(store.root.toString()).substring(0,16);prefs.put("tabs."+key,json.writeValueAsString(directoryTabs.stream().map(t->store.root.relativize(t.path).toString()).toList()));prefs.putInt("activeTab."+key,activeTab);}catch(Exception ignored){}}
    private void restoreTabs(){restoringTabs=true;try{var json=TAB_JSON;String value=prefs.get("tabs."+Disk.key(store.root.toString()).substring(0,16),"[]");for(String p:json.readValue(value,String[].class)){Path path=store.root.resolve(p).normalize();if(directoryTabs.size()<12&&path.startsWith(store.root)&&!path.startsWith(store.root.resolve(".journal"))&&Files.isDirectory(path,LinkOption.NOFOLLOW_LINKS)&&path.toRealPath().startsWith(store.root.toRealPath()))directoryTabs.add(new DirectoryTab(path));}}catch(Exception ignored){}if(directoryTabs.isEmpty())directoryTabs.add(new DirectoryTab(store.root));activeTab=Math.min(directoryTabs.size()-1,Math.max(0,prefs.getInt("activeTab."+Disk.key(store.root.toString()).substring(0,16),0)));current=directoryTabs.get(activeTab).path;fileSearch.clear();updateTabBar();restoringTabs=false;}
    private void updateTabBar(){tabsBar.getChildren().clear();for(int i=0;i<directoryTabs.size();i++){int index=i;DirectoryTab t=directoryTabs.get(i);String title=t.path.equals(store.root)?UiLanguage.text("Корень"):t.path.getFileName().toString();Button b=button(title,"folder",()->switchTab(index));b.setMaxWidth(180);b.setTooltip(new Tooltip(t.path.toString()));if(selectedDrive==null&&i==activeTab)b.getStyleClass().add("active-tab");spring(b,()->t.path,()->switchTab(index));installTabDrag(b,t);b.setOnContextMenuRequested(e->{ContextMenu menu=new AnimatedContextMenu(localizedItem("Отделить вкладку","external-link",()->detachTab(t)));menu.show(b,e.getScreenX(),e.getScreenY());});Button close=localizedButton("×",null,()->closeTab(index));close.setDisable(directoryTabs.size()<=1);HBox tab=row(b,close);tabsBar.getChildren().add(tab);}
        for(var provider:driveTabs.keySet()){
            Button tab=button(provider.disk,null,()->showDrive(provider));tab.setGraphic(ServiceMarks.mark(provider,true,17));
            if(selectedDrive==provider)tab.getStyleClass().add("active-tab");
            tabsBar.getChildren().add(row(tab,localizedButton("×",null,()->closeDrive(provider))));
        }
        tabsBar.getChildren().add(localizedButton("+",null,()->newTab(current)));MenuButton sources=new MenuButton(UiLanguage.text("Хранилища"));sources.getStyleClass().add("storage-selector");sources.setMaxHeight(Region.USE_PREF_SIZE);
        MorphMenuSkin.install(sources,()->theme,animations);
        for(var provider:CloudOAuth.Provider.values()){
            MenuItem item=localizedMenu(provider.disk,()->{if(cloudDrives.containsKey(provider))openCloudExplorer(provider);else openSettingsSection("settings-cloud");});
            item.setGraphic(ServiceMarks.mark(provider,true,20));sources.getItems().add(item);
        }tabsBar.getChildren().add(sources);}
    private static final DataFormat TAB_DRAG=new DataFormat("application/x-orbita-directory-tab");
    private static FxWorkspace tabDragOwner;private static DirectoryTab tabDragged;
    private boolean canDetachHere(DragEvent event){
        if(selectedDrive!=null||tabDragOwner!=this||tabDragged==null||busy||foreignComputer||!event.getDragboard().hasContent(TAB_DRAG))return false;
        return blankTabDropTarget(event.getPickResult().getIntersectedNode(),fileView);
    }
    static boolean blankTabDropTarget(Node picked,Node surface){
        for(Node n=picked;n!=null;n=n.getParent()){
            if(n==surface)return true;
            if(n instanceof ButtonBase||n instanceof TextInputControl||n instanceof ScrollBar||
                n instanceof IndexedCell<?> cell&&!cell.isEmpty())return false;
        }
        return false;
    }
    private void installTabDrag(Button button,DirectoryTab tab){
        button.setOnDragDetected(e->{if(busy||foreignComputer||!e.isPrimaryButtonDown())return;tabDragOwner=this;tabDragged=tab;Dragboard board=button.startDragAndDrop(TransferMode.MOVE);ClipboardContent payload=new ClipboardContent();payload.put(TAB_DRAG,"directory-tab");board.setContent(payload);button.disarm();e.consume();});
        button.setOnDragDone(e->{if(tabDragOwner!=this||tabDragged!=tab)return;tabDragOwner=null;tabDragged=null;if(e.getTransferMode()==null&&!busy){var point=new javafx.scene.robot.Robot().getMousePosition();double x=point.getX(),y=point.getY();if(x<stage.getX()||x>stage.getX()+stage.getWidth()||y<stage.getY()||y>stage.getY()+stage.getHeight())detachTab(tab);}e.consume();});
        tabsBar.setOnDragOver(e->{if(e.getDragboard().hasContent(TAB_DRAG)&&tabDragOwner!=null&&tabDragOwner.store==store&&!busy&&!tabDragOwner.busy&&!foreignComputer&&(tabDragOwner==this||directoryTabs.size()<12)){e.acceptTransferModes(TransferMode.MOVE);e.consume();}});
        tabsBar.setOnDragDropped(e->{if(!e.getDragboard().hasContent(TAB_DRAG)||tabDragOwner==null||tabDragged==null||tabDragOwner.store!=store||busy||tabDragOwner.busy||foreignComputer)return;FxWorkspace origin=tabDragOwner;DirectoryTab moving=tabDragged;int position=directoryTabs.size();for(int i=0;i<directoryTabs.size();i++){var bounds=tabsBar.getChildren().get(i).localToScreen(tabsBar.getChildren().get(i).getBoundsInLocal());if(bounds!=null&&e.getScreenX()<bounds.getMaxX()){position=i;break;}}origin.saveActiveTab();if(origin==this){int old=directoryTabs.indexOf(moving);if(old>=0){directoryTabs.remove(old);position=Math.min(position,directoryTabs.size());directoryTabs.add(position,moving);switchTabInternal(position);}}else if(directoryTabs.size()<12){saveActiveTab();origin.removeTransferredTab(moving);position=Math.min(position,directoryTabs.size());directoryTabs.add(position,moving);switchTabInternal(position);stage.toFront();}else return;tabDragOwner=null;tabDragged=null;e.setDropCompleted(true);e.consume();});
    }
    private void removeTransferredTab(DirectoryTab tab){directoryTabs.remove(tab);if(directoryTabs.isEmpty())directoryTabs.add(new DirectoryTab(store.root));switchTabInternal(Math.min(activeTab,directoryTabs.size()-1));}
    private void detachTab(DirectoryTab tab){if(store==null||busy||foreignComputer||!directoryTabs.contains(tab))return;saveActiveTab();FxWorkspace next=new FxWorkspace();next.extraWindow=true;next.initialSession=new Session(store,source,List.copyOf(all),offlineProfile);next.initialTab=tab;next.operations=operations;next.clipboardHistory=clipboardHistory;next.mutationGate=mutationGate;next.start(new Stage());next.clipboard=clipboard;next.cut=cut;removeTransferredTab(tab);next.stage.setX(stage.getX()+35);next.stage.setY(stage.getY()+35);}
    private void newTab(Path p){if(store==null||busy||p==null||directoryTabs.size()>=12)return;saveActiveTab();directoryTabs.add(new DirectoryTab(p));sound(NotificationSounds.Event.TAB_OPEN);switchTabInternal(directoryTabs.size()-1);}
    private void switchTab(int index){if(selectedDrive!=null)showDrive(null);if(busy||index==activeTab)return;saveActiveTab();switchTabInternal(index);}
    private void switchTabInternal(int index){if(selectedDrive!=null)showDrive(null);switchingTab=true;activeTab=index;DirectoryTab t=directoryTabs.get(index);current=t.path;back.clear();back.addAll(t.back);forward.clear();forward.addAll(t.forward);fileSearch.setText(t.query);clearFiles();tileSelection.addAll(t.selection);tabRestoreSelection=t.selection;switchingTab=false;updateTabBar();persistTabs();scan();}
    private void closeTab(int i){if(busy||directoryTabs.size()<=1)return;saveActiveTab();closedTabs.push(directoryTabs.remove(i));sound(NotificationSounds.Event.TAB_CLOSE);if(i<activeTab)activeTab--;else if(i==activeTab)activeTab=Math.min(i,directoryTabs.size()-1);switchTabInternal(activeTab);}
    private void reopenTab(){if(busy||closedTabs.isEmpty()||directoryTabs.size()>=12)return;saveActiveTab();directoryTabs.add(closedTabs.pop());switchTabInternal(directoryTabs.size()-1);}
    private void toggleSecond(){if(secondPanel!=null&&splitView.getItems().contains(secondPanel)){secondTiles.clear();splitView.getItems().clear();if(activePanel!=null){activePanel.getChildren().clear();fileNavigation.getChildren().add(Math.min(addressIndex,fileNavigation.getChildren().size()),addressStack);activePanel=null;}splitView.getItems().setAll(fileView);secondPanel=null;secondPath=null;rightActive=false;if(monitor!=null)monitor.watch(current);return;}if(store==null)return;secondPath=current;secondQuery=fileSearch.getText();secondSelection=List.of();secondBack.clear();secondForward.clear();secondEntries=List.of();rightActive=false;secondTiles=new VirtualFileTiles<>();secondTiles.setHgap(9);secondTiles.setVgap(9);secondScroll=new ScrollPane(secondTiles);secondScroll.setFitToWidth(true);secondTiles.attach(secondScroll);secondFiles=new ListView<>();secondFiles.getStyleClass().add("zebra-list");secondFiles.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);secondFiles.setCellFactory(l->new ListCell<>(){protected void updateItem(Path p,boolean empty){super.updateItem(p,empty);setText(empty||p==null?null:p.getFileName().toString());setGraphic(empty||p==null?null:coloredFileIcon(secondEntries.stream().filter(f->f.path().equals(p)).findFirst().orElse(new FileEntry(p,false,0,0)),18));} {setOnMouseClicked(e->{if(!isEmpty()){Path p=getItem();activateSecond(p);if(e.getClickCount()==2)openPath(p);e.consume();}});setOnDragDetected(e->{if(!isEmpty()){beginDrag(this,secondSelection.contains(getItem())?secondSelection:List.of(getItem()));e.consume();}});setOnDragDone(e->finishDrag());setOnDragOver(e->{if(!isEmpty()&&Files.isDirectory(getItem()))acceptDrag(e,getItem());});setOnDragDropped(e->{if(!isEmpty()&&Files.isDirectory(getItem()))drop(e,getItem());});}});secondBody=new StackPane();secondBody.setOnMouseClicked(e->{if(!e.isConsumed()){activateSecond(null);e.consume();}});secondBody.setOnDragOver(e->acceptDrag(e,secondPath));secondBody.setOnDragDropped(e->drop(e,secondPath));secondAddress.setAlignment(Pos.CENTER_LEFT);ScrollPane addressPane=new ScrollPane(secondAddress);addressPane.setFitToHeight(true);addressPane.setVbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);addressPane.setHbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);addressPane.setPrefHeight(38);addressPane.setMaxHeight(38);StackPane secondAddressStack=new StackPane(addressPane);secondAddressStack.getStyleClass().add("address-active");secondAddressStack.minHeightProperty().bind(controlHeight);secondAddressStack.prefHeightProperty().bind(controlHeight);secondAddressStack.maxHeightProperty().bind(controlHeight);secondPanel=new VBox(5,secondAddressStack,secondBody);VBox.setVgrow(secondBody,Priority.ALWAYS);secondPanel.setMinWidth(180);secondPanel.setId("second-file-panel");addressPane.setFitToWidth(true);addressPane.getStyleClass().add("breadcrumb-bar");addressPane.minHeightProperty().bind(controlHeight);addressPane.prefHeightProperty().bind(controlHeight);addressPane.maxHeightProperty().bind(controlHeight);addressIndex=fileNavigation.getChildren().indexOf(addressStack);fileNavigation.getChildren().remove(addressStack);splitView.getItems().clear();activePanel=new VBox(5,addressStack,fileView);VBox.setVgrow(fileView,Priority.ALWAYS);activePanel.setMinWidth(180);splitView.getItems().setAll(activePanel,secondPanel);splitView.setDividerPositions(.5);scanSecond();}
    private void activateSecond(Path selected){if(secondPanel==null||busy||secondPath==null)return;double divider=splitView.getDividerPositions()[0];Path previous=current;List<Path> prevSel=chosen();String prevQ=fileSearch.getText();List<FileEntry> prevEntries=lastEntries;Deque<Path> prevBack=new ArrayDeque<>(back),prevForward=new ArrayDeque<>(forward);current=secondPath;secondPath=previous;back.clear();back.addAll(secondBack);forward.clear();forward.addAll(secondForward);secondBack=prevBack;secondForward=prevForward;String q=secondQuery;secondQuery=prevQ;List<Path> newSel=selected==null?secondSelection:List.of(selected);secondSelection=prevSel;List<FileEntry> activeEntries=secondEntries;secondEntries=prevEntries;fileSearch.setText(q);double previousScroll=tileScroll.getVvalue(),nextScroll=secondScroll.getVvalue();clearFiles();tabRestoreSelection=newSel;renderFiles(activeEntries);tileScroll.setVvalue(nextScroll);secondScroll.setVvalue(previousScroll);rightActive=!rightActive;splitView.getItems().setAll(rightActive?List.of(secondPanel,activePanel):List.of(activePanel,secondPanel));splitView.setDividerPositions(divider);saveTabs();updateTabBar();renderSecond();scan();fileView.requestFocus();}
    private void secondGo(Path dest){if(secondPanel==null)return;activateSecond(null);go(dest);}
    private void scanSecond(){scanSecond(true);}
    private void scanSecond(boolean force){if(monitor!=null)monitor.watch(current,secondPath);if(secondPanel==null||secondPath==null||secondScanning||closed)return;Path path=secondPath;var ws=store;String q=secondQuery.toLowerCase(Locale.ROOT),order=fileSort.getValue();boolean desc=descending.isSelected();secondScanning=true;Thread.ofVirtual().start(()->{try{checked(ws,path);List<FileEntry> result=directoryIndex.read(path,q,fileComparator(order,desc),force,new DirectoryIndex.SortKey("",order,desc));Platform.runLater(()->{secondScanning=false;if(closed||secondPanel==null)return;if(ws!=store||!path.equals(secondPath)||!q.equals(secondQuery.toLowerCase(Locale.ROOT))||!Objects.equals(order,fileSort.getValue())||desc!=descending.isSelected()){scanSecond();return;}if(!result.equals(secondEntries)||secondAddress.getChildren().isEmpty()){secondEntries=List.copyOf(result);renderSecond();}});}catch(IOException e){Platform.runLater(()->{secondScanning=false;if(secondPanel!=null&&path.equals(secondPath)){secondEntries=List.of();renderSecond();}});}});}
    private void renderSecond(){if(secondPanel==null||secondPath==null)return;buildBreadcrumbs(secondAddress,secondPath,this::secondGo,()->{activateSecond(null);editAddress();});var filtered=filterTags(secondEntries);if(!Objects.toString(groupingMode.getValue(),"Без групп").equals("Без групп"))filtered=filtered.stream().filter(f->!collapsedGroups.contains(groupName(f,groupingMode.getValue()))).sorted(groupComparator(groupingMode.getValue()).thenComparing(fileComparator(fileSort.getValue(),descending.isSelected()))).toList();secondFiles.getItems().setAll(filtered.stream().map(FileEntry::path).toList());if(tileMode){double tw=Math.round(166*tileScale),th=Math.round(124*tileScale);secondTiles.setPrefTileWidth(tw);secondTiles.setPrefTileHeight(th);Map<Path,String> tags=store.tagsForListing();secondTiles.setItems(filtered,f->{ToggleButton t=new ToggleButton();t.getStyleClass().add("file-tile");t.setUserData(f.path());t.setPrefSize(tw,th);t.setMinSize(tw,th);t.setMaxSize(tw,th);Node icon=Icons.icon(fileIcon(f),(int)Math.round(32*tileScale));if(colorIcons)icon.setStyle("-jw-text:"+typeColor(f)+";-jw-accent:"+typeColor(f)+";");Label n=new Label(f.name());n.getStyleClass().add("file-name");n.setWrapText(true);n.setMaxWidth(tw-24);n.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);String tag=tags.get(f.path());Label detail=label(f.folder()?"Папка":formatSize(f.size()),"muted");detail.setStyle("-fx-font-size: 0.85em;");VBox g=new VBox(6,icon,n);if(tag!=null){String tc=tagColor(tag);if(tc==null)tc=tag.matches("custom:#[0-9a-fA-F]{6}:.+")?tag.substring(7,14):theme.accent();g.getChildren().addAll(detail,tagIndicator(tag,tc));}else g.getChildren().add(detail);g.setAlignment(Pos.CENTER);g.setMouseTransparent(true);t.setGraphic(g);t.setSelected(secondSelection.contains(f.path()));t.setOnMouseClicked(e->{activateSecond(f.path());if(e.getClickCount()==2)openPath(f.path());if(e.getButton()==MouseButton.SECONDARY)showContext(e.getScreenX(),e.getScreenY());e.consume();});if(f.folder())spring(t,()->f.path(),()->secondGo(f.path()));t.setOnDragDetected(e->{beginDrag(t,secondSelection.contains(f.path())?secondSelection:List.of(f.path()));e.consume();});t.setOnDragDone(e->finishDrag());if(f.folder()||fileIcon(f).equals("file-image"))t.getProperties().put("orbita.presentation",filePresentation.request(f.path(),f.modified(),f.size(),f.folder(),!f.folder(),details->{if(secondTiles==null||!secondTiles.getChildren().contains(t))return;if(details.count()!=null)detail.setText(details.count());if(details.thumbnail()!=null){var iv=new javafx.scene.image.ImageView(details.thumbnail());iv.setPreserveRatio(true);iv.setFitWidth(Math.min(tw-24,85*tileScale));iv.setFitHeight(44*tileScale);g.getChildren().set(0,iv);}}));return t;},List.of(theme,tileScale,colorIcons,tags));for(Node node:secondTiles.getChildren())((ToggleButton)node).setSelected(secondSelection.contains(node.getUserData()));if(!secondBody.getChildren().contains(secondScroll))secondBody.getChildren().setAll(secondScroll);}else{secondTiles.setItems(List.of(),null);if(!secondBody.getChildren().contains(secondFiles))secondBody.getChildren().setAll(secondFiles);}}
    private void newWindow(Path p){if(store==null||busy)return;if(foreignComputer){showNotice("Дополнительные окна недоступны во временном профиле");return;}FxWorkspace next=new FxWorkspace();next.extraWindow=true;next.initialSession=new Session(store,source,List.copyOf(all),offlineProfile);next.initialPath=p==null?store.root:p;next.operations=operations;next.clipboardHistory=clipboardHistory;next.mutationGate=mutationGate;next.start(new Stage());next.clipboard=clipboard;next.cut=cut;next.stage.setX(stage.getX()+35);next.stage.setY(stage.getY()+35);}
    private Map<Path,OrbitaFiles.Entry> recentData=Map.of();
    private Node recentPage(){
        VBox v=base("Недавние","Последние открытые файлы");
        recentFiles.setId("recent-files");recentFiles.setPlaceholder(localizedLabel("Здесь появятся открытые файлы этого профиля","muted"));
        FileBrowserUi.list(recentFiles);
        recentFiles.setCellFactory(l->new ListCell<>(){
            @Override protected void updateItem(Path p,boolean empty){
                super.updateItem(p,empty);setText(null);setGraphic(null);setTooltip(null);setOnMouseClicked(null);
                if(empty||p==null)return;
                var entry=recentData.get(p);if(entry==null)return;
                var line=FileBrowserUi.details(coloredFileIcon(new FileEntry(p,false,entry.size(),entry.modified()),18),entry,
                    (node,i)->FileBrowserUi.column(node,i,recentFiles,root,()->theme));
                Label location=label(Objects.toString(p.getParent(),""),"muted");
                location.setMinWidth(0);location.maxWidthProperty().bind(recentFiles.widthProperty().subtract(45));
                setGraphic(new VBox(2,line,location));setTooltip(new Tooltip(p.toString()));
                setOnMouseClicked(e->{if(e.getButton()==MouseButton.PRIMARY&&e.getClickCount()==2)openPath(p);});
            }
        });
        recentFiles.setOnKeyPressed(e->{Path p=recentFiles.getSelectionModel().getSelectedItem();if(p==null)return;if(e.getCode()==KeyCode.ENTER)openPath(p);else if(e.getCode()==KeyCode.SPACE){previewPath(p);}else return;e.consume();});recentFiles.setOnContextMenuRequested(e->{Path p=recentFiles.getSelectionModel().getSelectedItem();if(p==null)return;ContextMenu menu=new AnimatedContextMenu(localizedItem("Открыть", "folder-open",()->openPath(p)),localizedItem("Расположение", "folder",()->{go(p.getParent());show("Директории");}),localizedItem("Убрать из истории",null,()->{var ws=store;work("История…",()->{ws.mark("recent",p,null);return null;},x->refreshRecent());}));menu.setStyle(theme.css());menu.show(recentFiles,e.getScreenX(),e.getScreenY());});var recentLayer=OrbitaFiles.selectionLayer(recentFiles);recentFiles.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);VBox.setVgrow(recentLayer,Priority.ALWAYS);v.getChildren().add(recentLayer);return v;}
    private long recentRevision;
    private void refreshRecent(){
        if(store==null)return;
        var ws=store;
        long revision=++recentRevision;
        Thread.ofVirtual().start(()->{
            var result=OrbitaFiles.recentMetadata(ws.recentFiles());
            Platform.runLater(()->{
                if(store!=ws||revision!=recentRevision)return;
                var selected=new HashSet<>(recentFiles.getSelectionModel().getSelectedItems());
                recentData=result;recentFiles.getItems().setAll(result.keySet());
                recentFiles.getSelectionModel().clearSelection();
                for(int i=0;i<recentFiles.getItems().size();i++)if(selected.contains(recentFiles.getItems().get(i)))recentFiles.getSelectionModel().select(i);
            });
        });
    }
    private void globalSearch(){if(store==null)return;var ws=store;Dialog<ButtonType> d=new Dialog<>();styleDialog(d);UiLanguage.title(d,"Поиск по рабочей среде");TextField q=new TextField();UiLanguage.prompt(q,"Часть имени файла или папки");ListView<Path> list=new ListView<>();list.setCellFactory(l->new ListCell<>(){protected void updateItem(Path p,boolean empty){super.updateItem(p,empty);setText(empty||p==null?null:ws.root.relativize(p).toString());setGraphic(empty||p==null?null:Icons.icon(Files.isDirectory(p)?"folder":"file"));}});Label result=localizedLabel("Введите имя файла","muted");var generation=new java.util.concurrent.atomic.AtomicLong();PauseTransition debounce=new PauseTransition(Duration.millis(250));q.textProperty().addListener((o,a,b)->{long ticket=generation.incrementAndGet();debounce.stop();if(b.isBlank()){list.getItems().clear();result.setText("Введите имя файла");return;}debounce.setOnFinished(e->{result.setText("Поиск…");Thread.ofVirtual().start(()->{try{var found=WorkspaceSearch.find(ws.root,b,100000,250,()->generation.get()!=ticket);Platform.runLater(()->{if(generation.get()!=ticket||!d.isShowing())return;list.getItems().setAll(found.paths());result.setText("Найдено: "+found.paths().size()+(found.limited()?". Достигнут предел поиска":""));});}catch(IOException ex){Platform.runLater(()->{if(generation.get()==ticket)result.setText("Ошибка поиска: "+ex.getMessage());});}});});debounce.playFromStart();});d.addEventHandler(DialogEvent.DIALOG_HIDDEN,e->{generation.incrementAndGet();debounce.stop();});d.getDialogPane().setContent(new VBox(8,q,result,list));q.setText(fileSearch.getText());ButtonType open=new ButtonType(UiLanguage.text("Открыть"),ButtonBar.ButtonData.OK_DONE);d.getDialogPane().getButtonTypes().addAll(open,ButtonType.CANCEL);list.setOnMouseClicked(e->{if(e.getClickCount()==2){d.setResult(open);d.close();}});if(d.showAndWait().orElse(ButtonType.CANCEL)==open){Path p=list.getSelectionModel().getSelectedItem();if(p!=null){if(Files.isDirectory(p)){go(p);show("Директории");}else openPath(p);}}}
    private void clipboardDialog(){if(store==null)return;Dialog<ButtonType> d=new Dialog<>();styleDialog(d);UiLanguage.title(d,"Буфер обмена (Alt+V)");TextField q=new TextField();UiLanguage.prompt(q,"Поиск");ListView<ClipboardHistory.Entry> list=new ListView<>();Runnable refresh=()->list.getItems().setAll(clipboardHistory.search(q.getText()));list.setCellFactory(l->new ListCell<>(){protected void updateItem(ClipboardHistory.Entry entry,boolean empty){super.updateItem(entry,empty);setText(empty||entry==null?null:(entry.pinned()?"★ ":"")+entry.title());setGraphic(empty||entry==null?null:Icons.icon(entry.files().isEmpty()?"file-text":"clipboard"));}});refresh.run();q.textProperty().addListener((o,a,b)->refresh.run());d.getDialogPane().setContent(new VBox(8,q,localizedLabel("Файлы из истории вставляются как копии; записи сохраняются до закрытия JW.","muted"),list,row(localizedButton("Закрепить / открепить",null,()->{clipboardHistory.pin(list.getSelectionModel().getSelectedItem());refresh.run();}),localizedButton("Удалить",null,()->{clipboardHistory.remove(list.getSelectionModel().getSelectedItem());refresh.run();}),localizedButton("Очистить",null,()->{clipboardHistory.clear();refresh.run();}))));ButtonType use=new ButtonType(UiLanguage.text("Использовать"),ButtonBar.ButtonData.OK_DONE);d.getDialogPane().getButtonTypes().addAll(use,ButtonType.CANCEL);list.setOnMouseClicked(e->{if(e.getClickCount()==2){d.setResult(use);d.close();}});if(d.showAndWait().orElse(ButtonType.CANCEL)==use){var item=list.getSelectionModel().getSelectedItem();if(item!=null){if(item.files().isEmpty()){ClipboardContent c=new ClipboardContent();c.putString(item.text());Clipboard.getSystemClipboard().setContent(c);}else{clipboard=item.files().stream().filter(p->Files.exists(p,LinkOption.NOFOLLOW_LINKS)).toList();cut=false;SystemClipboard.publish(clipboard);refreshClipboard();if(!clipboard.isEmpty())paste();}}}}
    private Node tagIndicator(String tag,String color){Node glyph=Icons.icon("tag",12);glyph.setStyle("-jw-text:"+color+";");Label l=new Label(tagName(tag));l.setStyle("-fx-text-fill:"+color+";-fx-font-size:0.83em;");HBox r=row(glyph,l);r.setSpacing(4);r.setAlignment(Pos.CENTER);return r;}
    private List<FileEntry> filterTags(List<FileEntry> entries){String tag=tagFilter.getValue();if(store==null||tag==null||tag.equals("Все метки"))return entries;Map<Path,String> tags=store.tagsForListing();return entries.stream().filter(f->tag.equals("Без метки")?!tags.containsKey(f.path()):tag.equals(tagName(Objects.toString(tags.get(f.path()),"")))).toList();}
    private List<String> availableTags(){var list=new ArrayList<>(List.of("Важно","Для сдачи","custom:#dca36d:Оранжевая","custom:#8bb59b:Зелёная","custom:#d6cb81:Жёлтая"));if(store!=null)store.tagsForListing().values().stream().filter(t->t.startsWith("custom:")).distinct().sorted().filter(t->!list.contains(t)).forEach(list::add);list.add("Без метки");return list;}
    private void refreshTagFilters(){String old=tagFilter.getValue();var values=new ArrayList<String>();values.add("Все метки");availableTags().stream().map(FxWorkspace::tagName).distinct().forEach(values::add);if(!tagFilter.getItems().equals(values)){tagFilter.getItems().setAll(values);tagFilter.setValue(values.contains(old)?old:"Все метки");}}
    private static String tagColor(String tag){if(tag.matches("custom:#[0-9a-fA-F]{6}:.+"))return tag.substring(7,14);return switch(tag){case "Важно"->"#d77d7d";case "Для сдачи"->"#77b6a4";case "На проверке"->"#dca36d";case "Выполнено"->"#8bb59b";case "Сдать сегодня"->"#d6cb81";default->null;};}
    private void editBackground(){if(root.getRight()!=null)return;stage.setMaximized(true);Node inspector=backgroundAppearance.editor(stage,()->{root.setRight(null);root.requestLayout();},area->{String[] names={"Рабочий план","Задания","Календарь","Заметки","Директории","Недавние","GitHub","Загрузки","Настройки"};int index=area.ordinal()-BackgroundEngine.Area.PLAN.ordinal();if(index>=0&&index<names.length&&!page.equals(names[index]))show(names[index]);});root.setRight(inspector);if(root.getProperties().putIfAbsent("photo.select.area",true)==null)root.addEventFilter(MouseEvent.MOUSE_PRESSED,e->{if(!backgroundAppearance.editing()||e.getButton()!=MouseButton.PRIMARY||!(e.getTarget() instanceof Node n))return;Node right=root.getRight();for(Node x=n;x!=null;x=x.getParent())if(x==right)return;Map<BackgroundEngine.Area,Region> targets=backgroundTargets();for(Node x=n;x!=null;x=x.getParent()){for(var target:targets.entrySet())if(x==target.getValue()){backgroundAppearance.selectArea(target.getKey());return;}}});if(page.equals("Настройки"))show("Директории");root.applyCss();root.layout();}
    private Map<BackgroundEngine.Area,Region> backgroundTargets(){Map<BackgroundEngine.Area,Region> m=new EnumMap<>(BackgroundEngine.Area.class);m.put(BackgroundEngine.Area.WINDOW,root);m.put(BackgroundEngine.Area.SIDEBAR,sidebar);m.put(BackgroundEngine.Area.WORKSPACE,content);if(root.getTop() instanceof Region r)m.put(BackgroundEngine.Area.TITLE,r);if(footer!=null)m.put(BackgroundEngine.Area.STATUS,footer);String[] names={"Рабочий план","Задания","Календарь","Заметки","Директории","Недавние","GitHub","Загрузки","Настройки"};BackgroundEngine.Area[] areas={BackgroundEngine.Area.PLAN,BackgroundEngine.Area.TASKS,BackgroundEngine.Area.CALENDAR,BackgroundEngine.Area.NOTES,BackgroundEngine.Area.FILES,BackgroundEngine.Area.RECENT,BackgroundEngine.Area.GITHUB,BackgroundEngine.Area.DOWNLOADS,BackgroundEngine.Area.SETTINGS};for(int i=0;i<names.length;i++)if(page.equals(names[i])&&pages.get(names[i]) instanceof Region r)m.put(areas[i],r);return m;}

    private Node preferencesRow(){density.setId("workspace-density");density.setAccessibleText("Плотность интерфейса");density.getItems().setAll("Компактная","Стандартная","Просторная");density.setValue(prefs.get("density","Стандартная"));UiLanguage.choices(density,v->v);sizeControl(density);density.setOnAction(e->{prefs.put("density",density.getValue());applyDensity(theme);root.applyCss();root.layout();renderFiles(lastEntries);renderSecond();});CheckBox colored=UiLanguage.localized(new CheckBox(),"Цветные значки");colored.setSelected(colorIcons);colored.selectedProperty().addListener((o,a,b)->{colorIcons=b;prefs.putBoolean("colorIcons",b);renderFiles(lastEntries);renderSecond();recentFiles.refresh();driveTabs.values().forEach(CloudExplorer::refreshAppearance);});CheckBox autoOpen=UiLanguage.localized(new CheckBox(),"Открывать после создания");autoOpen.setSelected(prefs.getBoolean("openCreated",false));autoOpen.selectedProperty().addListener((o,a,b)->prefs.putBoolean("openCreated",b));Label densityHint=localizedLabel("Изменяет интервалы и размеры элементов, не масштабирует текст.","muted");densityHint.setWrapText(true);
        FlowPane densityRow=new FlowPane(12,8,density);densityRow.setAlignment(Pos.CENTER_LEFT);
        VBox appearance=new VBox(8,localizedLabel("Плотность интерфейса","section-title"),densityHint,densityRow,colored);appearance.getStyleClass().add("settings-subgroup");
        VBox navigation=new VBox(8,localizedLabel("Навигация","section-title"),sidebarController.settings(()->theme));navigation.getStyleClass().add("settings-subgroup");
        VBox fileBehavior=new VBox(8,localizedLabel("Поведение файлов","section-title"),autoOpen);fileBehavior.getStyleClass().add("settings-subgroup");
        return new VBox(16,appearance,navigation,fileBehavior);}
    private Node reminderSettings(){CheckBox automatic=new CheckBox("Напоминать об официальных заданиях за день");automatic.setSelected(prefs.getBoolean("reminders.auto",true));TextField time=new TextField(prefs.get("reminders.time","10:00"));time.setPrefColumnCount(5);time.disableProperty().bind(automatic.selectedProperty().not());automatic.setOnAction(e->prefs.putBoolean("reminders.auto",automatic.isSelected()));Runnable save=()->{try{prefs.put("reminders.time",java.time.LocalTime.parse(time.getText()).toString());}catch(Exception ex){time.setText(prefs.get("reminders.time","10:00"));}};time.setOnAction(e->save.run());time.focusedProperty().addListener((o,a,b)->{if(!b)save.run();});return new VBox(4,automatic,row(new Label("Время напоминания"),time),localizedButton("Личные напоминания",null,()->{if(academic!=null)academic.manageReminders();}));}
    private void toggleSidebar(){sidebarController.toggle();sound(NotificationSounds.Event.PANEL_TOGGLE);if(sidebarController.state.collapsed)UiLanguage.display(status,"Боковая панель скрыта. Ctrl+Shift+B для восстановления");}
    private void commands(){Dialog<ButtonType> d=new Dialog<>();styleDialog(d);UiLanguage.title(d,"Команды Орбиты");TextField q=new TextField();UiLanguage.prompt(q,"Команда или имя файла");ListView<String> list=new ListView<>();Map<String,Runnable> commands=new LinkedHashMap<>();for(String name:nav.keySet())commands.put(name,()->show(name));commands.put("Создать папку",()->{show("Директории");createType(CreationTemplates.DEFAULTS.getFirst());});commands.put("Импортировать файлы",this::importFiles);commands.put("Новая вкладка",()->newTab(current));commands.put("Поиск по всей рабочей среде",this::globalSearch);commands.put("Новое окно",()->newWindow(current));commands.put("Буфер обмена",this::clipboardDialog);commands.put("Две панели",()->{show("Директории");toggleSecond();});commands.put("Свернуть / развернуть боковую панель",this::toggleSidebar);commands.put("История уведомлений",this::notificationHistory);if(store!=null){for(Path p:store.marksForDisplay("pin").keySet())commands.put("Закреплено: "+p.getFileName(),()->{go(p);show("Директории");});for(Path p:store.marks("recent").keySet())commands.put("Недавние: "+p.getFileName(),()->openPath(p));for(FileEntry f:lastEntries)commands.put("Файл: "+f.name(),()->openPath(f.path()));}Runnable filter=()->{list.getItems().setAll(commands.keySet().stream().filter(k->k.toLowerCase(Locale.ROOT).contains(q.getText().toLowerCase(Locale.ROOT))).toList());list.getSelectionModel().selectFirst();};q.textProperty().addListener((o,a,b)->filter.run());filter.run();q.setOnKeyPressed(e->{if(e.getCode()==KeyCode.DOWN)list.getSelectionModel().selectNext();else if(e.getCode()==KeyCode.UP)list.getSelectionModel().selectPrevious();else if(e.getCode()==KeyCode.ENTER){d.setResult(ButtonType.OK);d.close();}});list.setOnMouseClicked(e->{if(e.getClickCount()==2){d.setResult(ButtonType.OK);d.close();}});d.getDialogPane().setContent(new VBox(8,q,list));d.getDialogPane().getButtonTypes().addAll(ButtonType.OK,ButtonType.CANCEL);Platform.runLater(q::requestFocus);if(d.showAndWait().orElse(ButtonType.CANCEL)==ButtonType.OK){Runnable action=commands.get(list.getSelectionModel().getSelectedItem());if(action!=null)action.run();}}
    private void decorate(Parent p,Theme t){if(p.getScene()!=null)MorphSurface.closeAll(p.getScene());if(p==root){applyDensity(t);}else if(p instanceof DialogPane){densityClass(p,prefs.get("density","Стандартная"));if(p.getScene()!=null){p.getScene().setFill(Color.web(t.background()));if(p.getScene().getWindow() instanceof Stage dialogStage)WindowChrome.scheme(dialogStage,t);}}if(p==root&&stage!=null&&stage.getStyle()==StageStyle.EXTENDED)HeaderBar.setSystemColorScheme(stage,Theme.contrast("#ffffff",t.background())>Theme.contrast("#000000",t.background())?javafx.application.ColorScheme.DARK:javafx.application.ColorScheme.LIGHT);p.setStyle(t.css());p.getStylesheets().setAll(getClass().getResource("jw.css").toExternalForm(),animations.stylesheet(),t.radiusStylesheet());applyHeadingFont(p);p.applyCss();p.layout();PackCheckBoxes.install(p);p.applyCss();applyGeometry(p,t.radius());p.layout();if(p==root&&backgroundAppearance!=null)backgroundAppearance.themeChanged(t);}
    /** CSS-origin geometry update: unlike setBackground this does not pin the old fill at USER origin. */
    @SuppressWarnings("unchecked") private static void applyGeometry(Parent parent,int radius){for(Node n:parent.getChildrenUnmodifiable()){
        if(n instanceof Region r&&!r.getStyleClass().contains("file-column-title")&&(r instanceof ButtonBase||r instanceof ComboBoxBase<?>||r instanceof TextField||r.getStyleClass().contains("settings-navigation")||r.getStyleClass().contains("sound-event-row"))&&!(r instanceof CheckBox)&&!(r instanceof RadioButton)){
            String style=r.getStyle().replaceAll("(?i)-fx-(?:background|border)-radius\\s*:[^;]*;?","");r.setStyle(style+";-fx-background-radius:"+radius+"px;-fx-border-radius:"+radius+"px;");r.applyCss();
            Background bg=r.getBackground();if(bg!=null&&!r.backgroundProperty().isBound()&&!bg.getFills().isEmpty()&&r.backgroundProperty() instanceof javafx.css.StyleableProperty<?> property){var fills=bg.getFills().stream().map(f->new BackgroundFill(f.getFill(),new CornerRadii(radius),f.getInsets())).toArray(BackgroundFill[]::new);((javafx.css.StyleableProperty<Background>)property).applyStyle(javafx.css.StyleOrigin.AUTHOR,new Background(fills,bg.getImages().toArray(BackgroundImage[]::new)));}
        }if(n instanceof Parent p)applyGeometry(p,radius);
    }}
    private static void densityClass(Parent p,String value){UiDensity.of(value).apply(p);}
    private void applyDensity(Theme t){
        String value=prefs.get("density","Стандартная");
        if(root.getScene()!=null)MorphSurface.closeAll(root.getScene());
        if(popupMotion!=null)popupMotion.dismiss();
        densityClass(root,value);
        controlHeight.set(UiDensity.of(value).controlHeight(t.fontSize()));
        for(Window window:Window.getWindows().stream().toList()){
            if(window instanceof Stage child&&child.getOwner()==stage&&child.isShowing()&&child.getScene()!=null){
                Parent pane=child.getScene().getRoot();MorphSurface.closeAll(pane.getScene());
                densityClass(pane,value);pane.applyCss();pane.layout();
            }
        }
    }
    private void apply(Theme t){if(!Objects.equals(theme,t))sound(NotificationSounds.Event.THEME_APPLIED);theme=t;decorate(root,t);for(var window:javafx.stage.Window.getWindows().stream().toList()){if(window.isShowing()&&window.getScene()!=null&&window.getScene().getRoot() instanceof DialogPane pane)decorate(pane,t);}for(FxWorkspace w:windows)if(w!=this){w.theme=t;w.decorate(w.root,t);if(w.editor!=null&&w.editor.isOpen())w.editor.applyTheme(t);}for(FxWorkspace w:windows){if(w.topNotices!=null)w.topNotices.themeChanged();if(w.popupMotion!=null)w.popupMotion.themeChanged(t);w.driveTabs.values().forEach(CloudExplorer::refreshAppearance);}if(current!=null)renderFiles(lastEntries);tasks.refresh();Node tv=root.lookup("#task-tiles");if(tv instanceof ItemTiles<?> tiles&&tiles.isVisible())tiles.refreshTiles();recentFiles.refresh();if(editor!=null&&editor.isOpen())editor.applyTheme(t);try{prefs.put("theme",t.json());for(FxWorkspace w:windows)if(w.repositoryBrowser!=null)w.repositoryBrowser.themeChanged();}catch(IOException e){error(e);}}
    private void themeEditor(ComboBox<String> presets){Dialog<ButtonType> d=new Dialog<>();styleDialog(d);UiLanguage.title(d,"Пользовательская тема");Theme original=theme;String[] names={"Фон","Боковая панель","Поверхность","Текст","Подпись","Акцент"};String[] colors={theme.background(),theme.sidebar(),theme.surface(),theme.text(),theme.muted(),theme.accent()};List<ColorPicker> picks=new ArrayList<>();GridPane grid=new GridPane();grid.setVgap(9);grid.setHgap(20);for(int i=0;i<names.length;i++){ColorPicker p=new ColorPicker(Color.web(colors[i]));picks.add(p);grid.addRow(i,label(names[i],null),p);}Slider radius=new DiscreteSlider(0,16,theme.radius()),size=new DiscreteSlider(12,20,theme.fontSize());radius.setId("theme-radius");size.setId("theme-font-size");Label radiusValue=localizedLabel("",null),fontValue=localizedLabel("",null);radiusValue.textProperty().bind(radius.valueProperty().asString("%.0f px"));fontValue.textProperty().bind(size.valueProperty().asString("%.0f px"));grid.addRow(6,localizedLabel("Скругление",null),radius,radiusValue);grid.addRow(7,localizedLabel("Размер текста",null),size,fontValue);java.util.function.Supplier<Theme> value=()->new Theme(1,"Пользовательская",hex(picks.get(0).getValue()),hex(picks.get(1).getValue()),hex(picks.get(2).getValue()),hex(picks.get(3).getValue()),hex(picks.get(4).getValue()),hex(picks.get(5).getValue()),(int)Math.round(radius.getValue()),(int)Math.round(size.getValue()));Button preview=localizedButton("Предпросмотр",null,()->{Theme t=value.get();decorate(root,t);decorate(d.getDialogPane(),t);});Runnable live=()->{try{Theme t=value.get();decorate(root,t);decorate(d.getDialogPane(),t);}catch(IllegalArgumentException ignored){}};radius.valueProperty().addListener((o,a,b)->live.run());size.valueProperty().addListener((o,a,b)->live.run());for(ColorPicker picker:picks)picker.valueProperty().addListener((o,a,b)->live.run());d.getDialogPane().setContent(new VBox(12,grid,preview));d.getDialogPane().getButtonTypes().addAll(ButtonType.OK,ButtonType.CANCEL);d.getDialogPane().lookupButton(ButtonType.OK).addEventFilter(javafx.event.ActionEvent.ACTION,e->{try{value.get();}catch(IllegalArgumentException ex){e.consume();error(ex);}});if(d.showAndWait().orElse(ButtonType.CANCEL)==ButtonType.OK){apply(value.get());refreshPresets(presets);}else decorate(root,original);}
    private static String hex(Color c){return String.format("#%02x%02x%02x",Math.round(c.getRed()*255),Math.round(c.getGreen()*255),Math.round(c.getBlue()*255));}
    private void importTheme(ComboBox<String> presets){FileChooser c=new FileChooser();c.getExtensionFilters().add(new FileChooser.ExtensionFilter("JSON","*.json"));File f=pickFile(c,false);if(f!=null)work("Импорт темы…",()->Theme.read(f.toPath()),t->{apply(t);refreshPresets(presets);});}
    private void exportTheme(){FileChooser c=new FileChooser();c.setInitialFileName("journal-theme.json");c.getExtensionFilters().add(new FileChooser.ExtensionFilter("JSON","*.json"));File f=pickFile(c,true);Theme t=theme;if(f!=null)work("Экспорт темы…",()->{t.write(f.toPath());return null;},v->{});}
}
