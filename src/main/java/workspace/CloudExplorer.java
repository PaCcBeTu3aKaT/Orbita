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
    private final Label status=new Label();
    private final HBox crumbs=new HBox(2);
    private final ScrollPane address=new ScrollPane(crumbs);
    private final MenuButton create=new MenuButton("Создать",Icons.icon("plus",18));
    private final MenuButton sort=new MenuButton("",Icons.icon("arrow-down-up",18));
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
    void animations(MotionEngine engine){
        animations=engine;
        Supplier<Theme> colors=()->Objects.requireNonNullElse(appearance.get(),Theme.GRAPHITE);
        MorphMenuSkin.install(create,colors,engine);MorphMenuSkin.install(sort,colors,engine);
    }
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
        setPadding(new javafx.geometry.Insets(0));setMinSize(0,0);FileBrowserUi.list(entries);entries.setId("cloud-files");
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

                HBox row=FileBrowserUi.details(fileIcon(e,18),metadataById.computeIfAbsent(e.id(),id->Metadata.from(e)),CloudExplorer.this::fit);
                setGraphic(row);setTooltip(new Tooltip(e.name()));
            }
        });
        entries.setPlaceholder(new Label("Нет объектов"));

        up.setText("");up.setTooltip(new Tooltip("Вверх"));up.setAccessibleText("Вверх");up.setGraphic(Icons.icon("arrow-up",18));
        up.setOnAction(e->ancestor(trash?0:Math.max(0,names.size()-1)));
        refresh.setText("");refresh.setGraphic(Icons.icon("refresh-cw",18));refresh.setTooltip(new Tooltip("Обновить"));refresh.setAccessibleText("Обновить");refresh.setOnAction(e->load(false));
        more.setOnAction(e->load(true));
        Button bin=iconButton("trash-2","Корзина",()->{if(available()&&!trash){remember();trash=true;navigate(1);}});
        create.getItems().add(UiComponents.menu("Создать папку",()->{if(trash||!listingReady)return;name("Новая папка","Новая папка").ifPresent(n->mutate(()->provider.mkdir(parent,n)));}));
        Button upload=iconButton("upload","Выгрузить",this::upload),download=iconButton("download","Скачать",this::download);
        sort.setTooltip(new Tooltip("Сортировка"));
        HBox header=header(sort);sort.setAccessibleText("Сортировка");
        crumbs.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        address.getStyleClass().add("breadcrumb-bar");address.setFitToHeight(true);address.setMinWidth(0);
        address.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);address.setVbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        StackPane path=new StackPane(address);path.setMinWidth(0);path.getStyleClass().add("address-active");HBox.setHgrow(path,Priority.ALWAYS);
        HBox navigation=new HBox(6,previous,following,up,refresh,path,search);
        navigation.setAlignment(javafx.geometry.Pos.CENTER_LEFT);navigation.getStyleClass().add("file-navigation");
        addEventFilter(javafx.scene.input.KeyEvent.KEY_PRESSED,e->{
            if(!available())return;
            if(e.isAltDown())switch(e.getCode()){
                case LEFT->previous.fire();case RIGHT->following.fire();case UP->up.fire();default->{return;}
            }
            else if(e.getCode()==javafx.scene.input.KeyCode.F5)refresh.fire();
            else if(e.isShortcutDown()&&e.getCode()==javafx.scene.input.KeyCode.F){focusSearch();search.selectAll();}
            else return;
            e.consume();
        });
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
        VBox table=new VBox(4,header,layer);table.setMinSize(0,0);VBox.setVgrow(layer,Priority.ALWAYS);
        surface.getChildren().setAll(table,tileLayer);
        surface.addEventFilter(javafx.scene.input.KeyEvent.KEY_PRESSED,e->{
            if(e.getCode()==javafx.scene.input.KeyCode.BACK_SPACE){up.fire();e.consume();}
            else if(tileMode&&e.isShortcutDown()&&e.getCode()==javafx.scene.input.KeyCode.A){
                entries.getSelectionModel().selectAll();e.consume();
            }
        });
        surface.getStyleClass().add("file-surface");surface.setMinHeight(0);VBox.setVgrow(surface,Priority.ALWAYS);
        modes=new ViewModeSwitch(false,()->motion.getAsBoolean(),show->{
            tileMode=show;table.setVisible(!show);table.setManaged(!show);tileLayer.setVisible(show);tileLayer.setManaged(show);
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
    private record Location(String parent,List<String> parents,List<String> names,boolean trash){}
    private final Deque<Location> back=new ArrayDeque<>(),forward=new ArrayDeque<>();
    private final Button previous=iconButton("chevron-left","Назад",()->history(back,forward,-1));
    private final Button following=iconButton("chevron-right","Вперёд",()->history(forward,back,1));
    private Location location(){return new Location(parent,List.copyOf(parents),List.copyOf(names),trash);}
    private void remember(){
        if(back.size()>=100)back.removeLast();
        back.push(location());forward.clear();
    }
    private void history(Deque<Location> from,Deque<Location> to,int direction){
        if(!available()||from.isEmpty())return;
        to.push(location());var target=from.pop();
        parent=target.parent();trash=target.trash();
        names.clear();names.addAll(target.names());parents.clear();parents.addAll(target.parents());
        navigate(direction);
    }
    private void ancestor(int depth){
        if(!available()||(!trash&&depth>=names.size()))return;
        remember();trash=false;
        while(names.size()>depth){names.pop();parent=parents.pop();}
        navigate(-1);
    }
    private void showPath(){
        previous.setDisable(back.isEmpty());following.setDisable(forward.isEmpty());
        up.setDisable(!trash&&parents.isEmpty());
        crumbs.getChildren().clear();
        List<String> path=new ArrayList<>();path.add(provider.label());
        if(trash)path.add("Корзина");else path.addAll(names.reversed());
        for(int i=0;i<path.size();i++){
            int depth=i;
            if(i>0)crumbs.getChildren().add(Icons.icon("chevron-right",14));
            Button part=new Button(path.get(i));part.getStyleClass().add("breadcrumb");
            part.setId("cloud-path-"+i);part.setMinWidth(Region.USE_PREF_SIZE);
            if(i<path.size()-1)part.setOnAction(e->ancestor(depth));
            else part.setOnAction(e->entries.requestFocus());
            crumbs.getChildren().add(part);
        }
        Platform.runLater(()->address.setHvalue(address.getHmax()));
    }
    private void navigate(int direction){
        if(animations!=null)animations.reset(surface);
        load(false,direction);
    }
    private void load(boolean append){load(append,0);}
    private void load(boolean append,int direction){
        if(!available())return;
        if(!append){listingReady=false;tileScroll.setVvalue(0);loaded.clear();seenCursors.clear();next="";render();metadataById.clear();more.setDisable(true);}
        if(direction!=0)search.clear();
        if(!append)showPath();
        String id=parent,cursor=append?next:"";boolean inTrash=trash;
        Set<String> ids=new HashSet<>();for(var item:loaded)ids.add(item.id());
        Set<String> cursors=Set.copyOf(seenCursors);
        request(()->{
            var p=provider.list(id,cursor,inTrash);
            validatePage(p,ids,cursors,cursor);
            return p;
        },p->{
            if(!cursor.isBlank())seenCursors.add(cursor);
            for(var item:p.entries())metadataById.put(item.id(),Metadata.from(item));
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
    private record Metadata(String name,boolean folder,long size,long modified) implements FileBrowserUi.Item {
        static Metadata from(FileProvider.Entry e){
            long timestamp=0;
            if(e.modified()!=null&&!e.modified().isBlank()){
                try{timestamp=java.time.OffsetDateTime.parse(e.modified()).toInstant().toEpochMilli();}
                catch(java.time.DateTimeException|ArithmeticException ignored){}
            }
            return new Metadata(e.name(),e.folder(),e.size(),timestamp);
        }
    }
    private final Map<String,Metadata> metadataById=new HashMap<>();
    private final Button[] headings=new Button[FileBrowserUi.COLUMNS.size()];
    private int sortIndex;
    private void fit(Region node,int index){
        FileBrowserUi.column(node,index,entries,this,()->Objects.requireNonNullElse(appearance.get(),Theme.GRAPHITE));
    }
    private HBox header(MenuButton sort){
        HBox bar=FileBrowserUi.header();
        for(int i=0;i<headings.length;i++){
            int index=i;
            Button b=headings[i]=new Button();
            b.setId("cloud-column-"+i);b.getStyleClass().add("file-column-title");fit(b,i);
            b.setOnAction(e->{descending=sortIndex==index&&!descending;sortIndex=index;render();});
            bar.getChildren().add(b);
            MenuItem option=new MenuItem(FileBrowserUi.COLUMNS.get(i));option.setOnAction(e->b.fire());
            sort.getItems().add(option);
        }
        return bar;
    }
    private boolean descending;
    private void render(){
        String q=search.getText().strip().toLowerCase(Locale.ROOT);
        for(int i=0;i<headings.length;i++)FileBrowserUi.sortTitle(headings[i],FileBrowserUi.COLUMNS.get(i),sortIndex==i,descending);
        Comparator<Metadata> order=FileBrowserUi.order(FileBrowserUi.COLUMNS.get(sortIndex),descending);
        var visible=loaded.stream().filter(e->e.name().toLowerCase(Locale.ROOT).contains(q))
            .sorted(Comparator.comparing(e->metadataById.get(e.id()),order)).toList();
        if(entries.getItems().equals(visible))return;
        Set<String> selected=new HashSet<>();for(var item:entries.getSelectionModel().getSelectedItems())selected.add(item.id());
        entries.getItems().setAll(visible);entries.getSelectionModel().clearSelection();
        for(int i=0;i<visible.size();i++)if(selected.contains(visible.get(i).id()))entries.getSelectionModel().select(i);
    }
    private void open(){var e=entries.getSelectionModel().getSelectedItem();if(!available()||trash||e==null)return;if(e.protectedEntry()){status.setText("Системная папка защищена");return;}if(e.folder()){remember();parents.push(parent);names.push(e.name());parent=e.id();navigate(1);}else preview(e);}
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
