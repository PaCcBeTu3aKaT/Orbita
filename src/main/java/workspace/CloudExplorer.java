package workspace;

import javafx.application.Platform;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.function.*;

/** A paged cloud directory window. No network request is performed on the FX thread. */
final class CloudExplorer extends VBox implements AutoCloseable {
    private final FileProvider provider;
    private final Window owner;
    private final BooleanSupplier active;
    private final Consumer<Throwable> errors;
    private final Supplier<List<FileProvider>> otherDrives;
    private final ListView<FileProvider.Entry> entries=new ListView<>();
    private final Label status=new Label(),address=new Label();
    private final Button more=new Button("Ещё"),up=new Button("Назад"),refresh=new Button("Обновить");
    private final Deque<String> parents=new ArrayDeque<>(),names=new ArrayDeque<>();
    private final List<FileProvider.Entry> loaded=new ArrayList<>();
    private final Set<String> seenCursors=new HashSet<>();
    private final TextField search=new TextField();
    private String parent,next="";
    private boolean trash,closed,listingReady;
    private Thread task;
    private FileProvider.Entry clipboard;
    private boolean cut;
    private final VirtualFileTiles<FileProvider.Entry> tiles=new VirtualFileTiles<>();
    private final ScrollPane tileScroll=new ScrollPane(tiles);
    private final StackPane tileLayer=new StackPane(tileScroll);
    private int anchor=-1;
    private boolean tileMode;
    private MotionEngine animations;
    private final StackPane surface=new StackPane();
    void animations(MotionEngine engine){animations=engine;}
    private ViewModeSwitch modes;
    private java.util.function.DoubleSupplier scale=()->1;
    private Supplier<Theme> appearance=()->null;
    private BooleanSupplier colored=()->false,motion=()->true;
    private javafx.scene.Node fileIcon(FileProvider.Entry e,int size){
        Theme t=appearance.get();return t==null?Icons.icon(FileGlyphs.role(e.name(),e.folder()),size):FileGlyphs.icon(e.name(),e.folder(),size,t,colored.getAsBoolean());
    }
    private static String metadata(FileProvider.Entry e){return e.folder()?"Папка":e.size()<0?"—":FxWorkspace.formatSize(e.size());}
    void appearance(Supplier<Theme> theme,BooleanSupplier colored,BooleanSupplier motion,java.util.function.DoubleSupplier scale){this.appearance=theme;this.colored=colored;this.motion=motion;this.scale=scale;refreshAppearance();}
    void refreshAppearance(){entries.refresh();refreshTiles();}
    void initialMode(boolean tiles){if(tiles!=tileMode){if(tiles)modes.grid.fire();else modes.list.fire();}}
    private void refreshTiles(){
        if(!tileMode)return;
        double size=Math.round(166*scale.getAsDouble());tiles.setPrefTileWidth(size);tiles.setPrefTileHeight(size);
        tiles.setItems(List.copyOf(entries.getItems()),this::tile);
    }
    private void select(int i,boolean shortcut,boolean shift){
        var model=entries.getSelectionModel();if(i<0||i>=entries.getItems().size())return;
        if(shift&&anchor>=0){if(!shortcut)model.clearSelection();model.selectRange(Math.min(i,anchor),Math.max(i,anchor)+1);}
        else if(shortcut){if(model.isSelected(i))model.clearSelection(i);else model.select(i);anchor=i;}
        else{model.clearAndSelect(i);anchor=i;}
    }
    private void updateTileSelection(){
        var model=entries.getSelectionModel();
        tiles.visibleNodes().forEach((i,n)->n.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("selected"),model.isSelected(i)));
    }
    private javafx.scene.Node tile(FileProvider.Entry entry){
        double width=tiles.getPrefTileWidth();int iconSize=(int)Math.round(32*scale.getAsDouble());
        Label caption=new Label(entry.name());caption.getStyleClass().add("file-name");caption.setAlignment(javafx.geometry.Pos.TOP_CENTER);caption.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);caption.setWrapText(true);caption.setMaxWidth(width-24);caption.setPrefHeight(34);caption.setMinHeight(34);caption.setTextOverrun(OverrunStyle.ELLIPSIS);
        Label detail=new Label(metadata(entry));detail.getStyleClass().add("muted");detail.setStyle("-fx-font-size: 0.85em;");
        VBox graphic=new VBox(4,fileIcon(entry,iconSize),caption,detail);graphic.setAlignment(javafx.geometry.Pos.CENTER);graphic.setMouseTransparent(true);
        StackPane tile=new StackPane(graphic);tile.getStyleClass().add("file-tile");tile.setFocusTraversable(true);tile.setUserData(entry);tile.setAccessibleText(entry.name());tile.setAlignment(javafx.geometry.Pos.CENTER);
        Tooltip.install(tile,new Tooltip(entry.name()));int i=entries.getItems().indexOf(entry);
        tile.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("selected"),entries.getSelectionModel().isSelected(i));
        tile.setOnMouseClicked(e->{if(e.getButton()==javafx.scene.input.MouseButton.PRIMARY){tile.requestFocus();select(i,e.isShortcutDown(),e.isShiftDown());if(e.getClickCount()==2)open();e.consume();}});
        tile.setOnContextMenuRequested(e->{if(!entries.getSelectionModel().isSelected(i))select(i,false,false);actionsMenu().show(tile,e.getScreenX(),e.getScreenY());e.consume();});
        tile.setOnKeyPressed(e->{switch(e.getCode()){case ENTER->{select(i,false,false);open();e.consume();}case SPACE->{select(i,e.isShortcutDown(),e.isShiftDown());e.consume();}default->{}}});
        if(animations!=null)animations.hover(tile);
        return tile;
    }
    private Button iconButton(String role,String caption,Runnable action){Button b=new Button("",Icons.icon(role,18));b.setTooltip(new Tooltip(caption));b.setAccessibleText(caption);b.setOnAction(e->action.run());return b;}

    @FunctionalInterface private interface Request<T>{T run()throws Exception;}
    CloudExplorer(FileProvider provider,Window owner,BooleanSupplier active,Consumer<Throwable> errors){
        this(provider,owner,active,errors,List::of);
    }
    CloudExplorer(FileProvider provider,Window owner,BooleanSupplier active,Consumer<Throwable> errors,Supplier<List<FileProvider>> otherDrives){
        super(9);this.otherDrives=otherDrives;this.provider=provider;this.owner=owner;this.active=active;this.errors=errors;parent=provider.rootId();
        setPadding(new javafx.geometry.Insets(0));setMinSize(0,0);entries.getStyleClass().add("file-list");entries.setId("cloud-files");
        search.setPromptText("Поиск в папке");search.setMinWidth(80);search.textProperty().addListener((o,old,value)->render());
        entries.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
        entries.setCellFactory(v->new ListCell<>(){
            @Override protected void updateItem(FileProvider.Entry e,boolean empty){
                super.updateItem(e,empty);setText(null);
                setOnMouseClicked(empty||e==null?null:event->{
                    if(event.getButton()==javafx.scene.input.MouseButton.PRIMARY&&event.getClickCount()==2){
                        getListView().getSelectionModel().clearAndSelect(getIndex());open();event.consume();
                    }
                });
                if(empty||e==null){setGraphic(null);setTooltip(null);return;}
                Label name=new Label(e.name());name.setMaxWidth(Double.MAX_VALUE);HBox.setHgrow(name,Priority.ALWAYS);
                Label detail=new Label(metadata(e));detail.getStyleClass().add("muted");detail.setMinWidth(90);
                HBox row=new HBox(10,fileIcon(e,20),name,detail);row.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
                setGraphic(row);setTooltip(new Tooltip(e.name()));
            }
        });
        entries.setPlaceholder(new Label("Нет объектов"));

        up.setText("");up.setTooltip(new Tooltip("Вверх"));up.setAccessibleText("Вверх");up.setGraphic(Icons.icon("arrow-up",18));
        up.setOnAction(e->{if(trash){trash=false;parent=provider.rootId();parents.clear();names.clear();navigate(-1);}else if(!parents.isEmpty()){parent=parents.pop();names.pop();navigate(-1);}});
        refresh.setText("");refresh.setGraphic(Icons.icon("refresh-cw",18));refresh.setTooltip(new Tooltip("Обновить"));refresh.setAccessibleText("Обновить");refresh.setOnAction(e->load(false));
        more.setOnAction(e->load(true));
        Button bin=iconButton("trash-2","Корзина",()->{if(!trash){trash=true;navigate(1);}});
        MenuButton create=new MenuButton("Создать",Icons.icon("plus",18));
        create.getItems().add(UiComponents.menu("Создать папку",()->{if(trash||!listingReady)return;name("Новая папка","Новая папка").ifPresent(n->mutate(()->provider.mkdir(parent,n)));}));
        Button upload=iconButton("upload","Выгрузить",this::upload),download=iconButton("download","Скачать",this::download);
        MenuButton sort=new MenuButton("",Icons.icon("arrow-down-up",18));sort.setTooltip(new Tooltip("Сортировка"));
        RadioMenuItem asc=new RadioMenuItem("По имени (А–Я)"),desc=new RadioMenuItem("По имени (Я–А)");ToggleGroup order=new ToggleGroup();asc.setToggleGroup(order);desc.setToggleGroup(order);asc.setSelected(true);
        asc.setOnAction(e->{descending=false;render();});desc.setOnAction(e->{descending=true;render();});sort.getItems().setAll(asc,desc);
        address.getStyleClass().add("muted");address.setMaxWidth(Double.MAX_VALUE);HBox.setHgrow(address,Priority.ALWAYS);
        HBox navigation=new HBox(6,up,refresh,address,search);navigation.setAlignment(javafx.geometry.Pos.CENTER_LEFT);navigation.getStyleClass().add("file-navigation");
        HBox.setHgrow(search,Priority.SOMETIMES);
        var layer=OrbitaFiles.selectionLayer(entries);layer.setMinHeight(0);
        entries.setOnContextMenuRequested(e->{ContextMenu menu=actionsMenu();menu.show(entries,e.getScreenX(),e.getScreenY());e.consume();});
        entries.setOnKeyPressed(e->{if(e.getCode()==javafx.scene.input.KeyCode.ENTER){open();e.consume();}});
        tiles.setPrefTileWidth(166);tiles.setPrefTileHeight(166);tiles.setHgap(8);tiles.setVgap(8);tiles.setPadding(new javafx.geometry.Insets(4));tiles.setAlignment(javafx.geometry.Pos.TOP_LEFT);
        tileScroll.setFitToWidth(true);tileScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);tileScroll.getStyleClass().add("file-tile-scroll");tiles.attach(tileScroll);
        tileLayer.setMinHeight(0);tileLayer.setVisible(false);tileLayer.setManaged(false);
        RangeSelection.install(tileLayer,tileScroll,entries.getSelectionModel(),tiles::visibleNodes);
        entries.getItems().addListener((javafx.collections.ListChangeListener<FileProvider.Entry>)c->{anchor=-1;refreshTiles();});
        entries.getSelectionModel().getSelectedIndices().addListener((javafx.collections.ListChangeListener<Integer>)c->updateTileSelection());
        surface.getChildren().setAll(layer,tileLayer);
        surface.addEventFilter(javafx.scene.input.KeyEvent.KEY_PRESSED,e->{
            if(e.getCode()==javafx.scene.input.KeyCode.BACK_SPACE){up.fire();e.consume();}
            else if(tileMode&&e.isShortcutDown()&&e.getCode()==javafx.scene.input.KeyCode.A){
                entries.getSelectionModel().selectAll();e.consume();
            }
        });
        surface.getStyleClass().add("file-surface");surface.setMinHeight(0);VBox.setVgrow(surface,Priority.ALWAYS);
        modes=new ViewModeSwitch(false,()->motion.getAsBoolean(),show->{
            tileMode=show;layer.setVisible(!show);layer.setManaged(!show);tileLayer.setVisible(show);tileLayer.setManaged(show);
            if(show){refreshTiles();int selected=entries.getSelectionModel().getSelectedIndex();if(selected>=0)tiles.reveal(selected);}else tiles.clear();
        });
        modes.grid.setId("cloud-tiles");modes.list.setId("cloud-list-mode");
        Region spacer=new Region();HBox.setHgrow(spacer,Priority.ALWAYS);
        HBox actions=new HBox(6,create,upload,download,spacer,sort,modes,bin);actions.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        status.getStyleClass().add("muted");status.setMaxWidth(Double.MAX_VALUE);HBox.setHgrow(status,Priority.ALWAYS);
        more.managedProperty().bind(more.visibleProperty());more.visibleProperty().bind(more.disabledProperty().not());
        getChildren().addAll(navigation,actions,surface,new HBox(8,status,more));
        load(false);
    }
    boolean inProgress(){return task!=null;}
    void focusSearch(){search.requestFocus();search.selectAll();}
    private ContextMenu actionsMenu(){ContextMenu menu=new AnimatedContextMenu();if(trash)menu.getItems().add(item("Восстановить",()->selectedOperation(provider::restore)));else menu.getItems().addAll(item("Открыть",this::open),item("Скачать",this::download),item("Переименовать",this::rename),item("Копировать",()->copy(false)),item("Копировать на другой диск…",this::copyOtherDrive),item("Вырезать",()->copy(true)),item("Вставить",this::paste),item("В корзину",()->{if(confirm("Переместить выбранные файлы в облачную корзину?"))selectedOperation(provider::trash);}));return menu;}
    private Button button(String text,Runnable run){Button b=new Button(text);b.setOnAction(e->run.run());return b;}
    private MenuItem item(String text,Runnable run){return UiComponents.menu(text,run);}
    private boolean usable(){return !closed&&active.getAsBoolean();}
    private boolean available(){return usable()&&task==null;}
    private <T> void request(Request<T> operation,Consumer<T> success){if(!available())return;status.setText("Выполняется…");setDisable(true);task=Thread.ofVirtual().start(()->{try{T result=operation.run();Platform.runLater(()->{task=null;setDisable(false);if(usable())success.accept(result);});}catch(Exception ex){Platform.runLater(()->{task=null;setDisable(false);if(usable()){status.setText("Операция не завершена");errors.accept(ex);}});}});}
    private void navigate(int direction){
        if(animations!=null)animations.reset(surface);
        load(false,direction);
    }
    private void load(boolean append){load(append,0);}
    private void load(boolean append,int direction){
        if(!available())return;
        if(!append){listingReady=false;tileScroll.setVvalue(0);loaded.clear();seenCursors.clear();next="";render();more.setDisable(true);}
        if(direction!=0)search.clear();
        up.setDisable(!trash&&parents.isEmpty());
        address.setText(provider.label()+" / "+(trash?"Корзина":String.join(" / ",names.reversed())));
        String id=parent,cursor=append?next:"";boolean inTrash=trash;
        Set<String> ids=new HashSet<>();for(var item:loaded)ids.add(item.id());
        Set<String> cursors=Set.copyOf(seenCursors);
        request(()->{
            var p=provider.list(id,cursor,inTrash);
            validatePage(p,ids,cursors,cursor);
            return p;
        },p->{
            if(!cursor.isBlank())seenCursors.add(cursor);
            loaded.addAll(p.entries());next=Objects.toString(p.next(),"");listingReady=true;
            render();
            if(direction!=0&&animations!=null&&getScene()!=null&&isVisible())animations.folder(surface,direction);
            status.setText("Загружено: "+loaded.size());more.setDisable(next.isBlank());
        });
    }
    static void validatePage(FileProvider.Page p,Set<String> loadedIds,Set<String> previousCursors,String cursor)throws IOException{
        var ids=new HashSet<>(loadedIds);
        for(var e:p.entries())if(e.id()==null||e.id().isBlank()||!ids.add(e.id()))throw new IOException("Повтор объекта облачного диска");
        String next=Objects.toString(p.next(),"");
        if(!next.isBlank()&&(next.equals(cursor)||previousCursors.contains(next)||previousCursors.size()>=999))throw new IOException("Некорректная пагинация облачного диска");
    }
    private boolean descending;
    private void render(){
        String q=search.getText().strip().toLowerCase(Locale.ROOT);
        var visible=loaded.stream().filter(e->e.name().toLowerCase(Locale.ROOT).contains(q)).sorted(Comparator.comparing(FileProvider.Entry::folder).reversed().thenComparing(FileProvider.Entry::name,descending?String.CASE_INSENSITIVE_ORDER.reversed():String.CASE_INSENSITIVE_ORDER)).toList();
        if(entries.getItems().equals(visible))return;
        Set<String> selected=new HashSet<>();for(var item:entries.getSelectionModel().getSelectedItems())selected.add(item.id());
        entries.getItems().setAll(visible);entries.getSelectionModel().clearSelection();
        for(int i=0;i<visible.size();i++)if(selected.contains(visible.get(i).id()))entries.getSelectionModel().select(i);
    }
    private void open(){var e=entries.getSelectionModel().getSelectedItem();if(!available()||trash||e==null)return;if(e.protectedEntry()){status.setText("Системная папка защищена");return;}if(e.folder()){parents.push(parent);names.push(e.name());parent=e.id();navigate(1);}else preview(e);}
    private Optional<String> name(String header,String value){TextInputDialog d=new TextInputDialog(value);if(theme!=null)theme.accept(d);else d.initOwner(owner);d.setTitle(provider.label());d.setHeaderText(header);return d.showAndWait().map(String::strip).filter(s->!s.isBlank());}
    private boolean confirm(String text){Alert d=new Alert(Alert.AlertType.CONFIRMATION,text,ButtonType.OK,ButtonType.CANCEL);if(theme!=null)theme.accept(d);else d.initOwner(owner);return d.showAndWait().orElse(ButtonType.CANCEL)==ButtonType.OK;}
    private void mutate(Request<?> request){request(request,x->load(false));}
    private void rename(){var e=entries.getSelectionModel().getSelectedItem();if(!available()||e==null||e.protectedEntry())return;name("Новое имя",e.name()).ifPresent(n->mutate(()->{provider.rename(e,n);return null;}));}
    @FunctionalInterface private interface Operation{void run(FileProvider.Entry e)throws IOException;}
    private void selectedOperation(Operation operation){var selected=List.copyOf(entries.getSelectionModel().getSelectedItems());if(selected.isEmpty()||selected.stream().anyMatch(FileProvider.Entry::protectedEntry))return;mutate(()->{for(var e:selected)operation.run(e);return null;});}
    private Consumer<Dialog<?>> theme;
    private Path localRoot;
    private Consumer<Path> viewer;
    private final List<Path> temporaryFiles=new ArrayList<>();
    void configure(Consumer<Dialog<?>> theme,Path localRoot,Consumer<Path> viewer){
        this.theme=theme;this.localRoot=localRoot;this.viewer=viewer;
    }
    private void preview(FileProvider.Entry entry){
        if(viewer==null){download();return;}
        if(entry.size()>80L*1024*1024){status.setText("Для большого файла выберите «Скачать»");return;}
        request(()->{
            String name=CloudDrive.exportName(entry);CloudDrive.validateName(name);
            Path dir=Files.createTempDirectory("orbita-view-");
            synchronized(temporaryFiles){if(closed){PreviewProcess.removeTree(dir);throw new IOException("Вкладка закрыта");}temporaryFiles.add(dir);}
            Path file=dir.resolve(name).normalize();
            if(!dir.equals(file.getParent()))throw new IOException("Недопустимое имя файла");
            provider.download(entry,file);
            return file;
        },file->{status.setText("Просмотр · "+entry.name());viewer.accept(file);});
    }
    private void upload(){if(!available()||trash||!listingReady)return;FileChooser chooser=new FileChooser();var files=theme==null?chooser.showOpenMultipleDialog(owner):OrbitaFiles.choose(localRoot,localRoot,theme).stream().map(Path::toFile).toList();if(files==null||files.isEmpty())return;String id=parent;mutate(()->{for(var f:files)provider.upload(f.toPath(),id,f.getName());return null;});}
    private void download(){if(!available()||trash)return;var selected=List.copyOf(entries.getSelectionModel().getSelectedItems());if(selected.isEmpty()||selected.stream().anyMatch(e->e.folder()||e.protectedEntry()))return;DirectoryChooser chooser=new DirectoryChooser();var dir=theme==null?chooser.showDialog(owner):OrbitaFiles.request(OrbitaFiles.Mode.DIRECTORY,localRoot,localRoot,theme,"Куда скачать файлы","",List.of(),List.of(),null).stream().findFirst().map(Path::toFile).orElse(null);if(dir==null)return;request(()->{Path root=dir.toPath().toAbsolutePath().normalize();for(var e:selected){String name=CloudDrive.exportName(e);CloudDrive.validateName(name);Path dest=root.resolve(name).normalize();if(!root.equals(dest.getParent()))throw new IOException("Недопустимый путь");provider.download(e,dest);}return null;},x->status.setText("Файлы скачаны"));}
    private record Target(FileProvider provider){public String toString(){return provider.label();}}
    private void copyOtherDrive(){
        if(!available()||trash||!listingReady)return;
        var selected=List.copyOf(entries.getSelectionModel().getSelectedItems());
        if(selected.size()!=1||selected.getFirst().folder()||selected.getFirst().protectedEntry()){
            status.setText("Выберите один обычный файл");return;
        }
        var targets=otherDrives.get().stream().filter(p->p!=provider).map(Target::new).toList();
        if(targets.isEmpty()){status.setText("Подключите другой диск в настройках");return;}
        ChoiceDialog<Target> dialog=new ChoiceDialog<>(targets.getFirst(),targets);
        if(theme!=null)theme.accept(dialog);else dialog.initOwner(owner);dialog.setTitle("Копирование между дисками");dialog.setHeaderText("Выберите диск (корневая папка)");
        dialog.showAndWait().ifPresent(target->{
            if(!confirm("Скопировать файл «"+selected.getFirst().name()+"» в корень "+target.provider().label()+"? Исходный файл останется на своём диске."))return;
            request(()->{CloudTransfer.copy(provider,selected.getFirst(),target.provider(),target.provider().rootId());return null;},
                ignored->status.setText("Копия проверена. Исходный файл сохранён"));
        });
    }
    private void copy(boolean move){var e=entries.getSelectionModel().getSelectedItem();if(e==null||e.protectedEntry()||trash)return;clipboard=e;cut=move;status.setText(move?"Объект выбран для перемещения":"Объект скопирован");}
    private void paste(){if(!available()||trash||!listingReady||clipboard==null)return;var entry=clipboard;boolean move=cut;String id=parent;request(()->{if(move)provider.move(entry,id,entry.name());else provider.copy(entry,id,entry.name());return null;},ignored->{if(move)clipboard=null;load(false);});}
    @Override public void close(){closed=true;if(animations!=null)animations.reset(surface);Thread current=task;if(current!=null)current.interrupt();
        Thread.ofVirtual().start(()->{
            if(current!=null)try{current.join();}catch(InterruptedException ex){Thread.currentThread().interrupt();}
            synchronized(temporaryFiles){for(Path path:temporaryFiles)try{PreviewProcess.removeTree(path);}catch(Exception ignored){}}
        });}
}
