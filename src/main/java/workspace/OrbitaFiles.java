package workspace;

import javafx.application.Platform;
import javafx.geometry.*;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.input.*;
import javafx.scene.layout.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.Consumer;

/** Local multiselect dialog shared by submission and directory import. */
final class OrbitaFiles {
    private record Entry(Path path,boolean folder,long size,long modified) {
        Entry(Path path,boolean folder){this(path,folder,-1,0);}
        String title(){return path.getFileName()==null?path.toString():path.getFileName().toString();}
        FxWorkspace.FileEntry file(){return new FxWorkspace.FileEntry(path,folder,size,modified);}
    }
    private FileBrowserUi.Context ui;
    private final String[] columns={"Имя","Тип","Размер","Дата изменения"};
    private final Button[] headings=new Button[4];
    private final HBox crumbs=new HBox(2);
    private final ScrollPane trail=new ScrollPane(crumbs);
    private final VBox computer=new VBox(8),driveLinks=new VBox(5);
    private final ScrollPane devices=new ScrollPane(computer);
    private final StackPane views=new StackPane();
    private final javafx.animation.Timeline poll=new javafx.animation.Timeline();
    private final Map<Path,String> placesByPath=new LinkedHashMap<>();
    private boolean gridMode;
    private int sortIndex;
    private Path workspace;
    private long deviceRequest;
    private boolean probing;
    private static final java.util.prefs.Preferences prefs=java.util.prefs.Preferences.userNodeForPackage(OrbitaFiles.class).node("chooser");
    private final Dialog<List<Path>> dialog=new Dialog<>();
    private final ListView<Entry> list=new ListView<>();
    private final TextField address=new TextField(),search=new TextField();
    private final Label status=new Label();
    enum Mode { OPEN, MULTIPLE, DIRECTORY, SAVE }
    private Mode mode=Mode.MULTIPLE;
    private ButtonType accept;
    private String title;
    private List<String> patterns=List.of();
    private List<Path> recent=List.of();
    private final TextField name=new TextField();
    private boolean ready,reverse;
    private java.util.function.Consumer<Path> preview;
    private static double width=810,height=540;
    static List<Path> request(Mode mode,Path initial,Path root,Consumer<Dialog<?>> theme,String title,
            String fileName,List<String> patterns,List<Path> recent,Consumer<Path> preview){
        var picker=new OrbitaFiles();picker.mode=mode;picker.title=title;picker.patterns=patterns;
        picker.name.setText(Objects.toString(fileName,""));picker.preview=preview;picker.recent=recent;
        theme.accept(picker.dialog);picker.build(initial,root);
        try{return picker.dialog.showAndWait().orElse(List.of());}
        finally{
            picker.revision++;if(picker.worker!=null)picker.worker.interrupt();
            var pane=picker.dialog.getDialogPane();
            if(pane.getWidth()>360){width=pane.getWidth();height=pane.getHeight();prefs.putDouble("width",width);prefs.putDouble("height",height);}
        }
    }
    static boolean matches(String name,List<String> patterns){
        return patterns.isEmpty()||patterns.stream().anyMatch(x->x.equals("*")||x.equals("*.*")
            ||(x.startsWith("*.")&&name.toLowerCase(Locale.ROOT).endsWith(x.substring(1).toLowerCase(Locale.ROOT))));
    }
    static Path destination(Path parent,String value){
        String n=value.strip();
        if(n.isBlank()||n.equals(".")||n.equals("..")||n.contains("/")||n.contains("\\")||n.contains(":"))return null;
        try{Path result=parent.resolve(n).normalize();return parent.equals(result.getParent())?result:null;}
        catch(InvalidPathException ex){return null;}
    }

    private record Location(Path directory,boolean recent,boolean computer) {
        Location(Path path,boolean recent){this(path,recent,false);}
    }
    private Location location;
    private final Deque<Location> back=new ArrayDeque<>(),forward=new ArrayDeque<>();
    private final Button previous=new Button("",Icons.icon("chevron-left")),next=new Button("",Icons.icon("chevron-right")),up=new Button("",Icons.icon("chevron-up"));
    private List<Entry> entries=List.of();
    private Path folder;
    private long revision;
    private Thread worker;
    static List<Path> choose(Path initial,Path root,Consumer<Dialog<?>> theme){
        return request(Mode.MULTIPLE,initial,root,theme,"Выбор файлов","",List.of(),List.of(),null);
    }
    private void build(Path initial,Path root){
        dialog.setTitle(title==null||title.isBlank()?"Выбор файлов":title);dialog.setResizable(true);
        accept=new ButtonType(switch(mode){case DIRECTORY->"Выбрать папку";case SAVE->"Сохранить";case OPEN->"Открыть";case MULTIPLE->"Добавить файлы";},ButtonBar.ButtonData.OK_DONE);
        workspace=root.toAbsolutePath().normalize();
        var pane=dialog.getDialogPane();
        ui=(FileBrowserUi.Context)pane.getProperties().get(FileBrowserUi.class);
        if(ui==null)ui=new FileBrowserUi.Context(()->Theme.GRAPHITE,new MotionEngine(),()->false);
        var density=UiDensity.from(pane);double unit=density.controlHeight(ui.theme().get().fontSize());
        pane.getButtonTypes().addAll(accept,new ButtonType(UiLanguage.text("Отмена"),ButtonBar.ButtonData.CANCEL_CLOSE));pane.setPrefSize(prefs.getDouble("width",width),prefs.getDouble("height",height));
        dialog.addEventHandler(DialogEvent.DIALOG_HIDDEN,e->{poll.stop();deviceRequest++;revision++;if(worker!=null)worker.interrupt();ui.motion().reset(views);});
        list.setMinSize(0,0);FileBrowserUi.list(list);
        pane.lookupButton(accept).setDisable(true);
        list.setId("orbita-file-list");list.getSelectionModel().setSelectionMode(mode==Mode.MULTIPLE?SelectionMode.MULTIPLE:SelectionMode.SINGLE);
        list.setCellFactory(v->new ListCell<>(){
            protected void updateItem(Entry e,boolean empty){
                super.updateItem(e,empty);setText(null);setGraphic(null);setTooltip(null);
                setOnContextMenuRequested(empty||e==null?null:event->{context(e).show(this,event.getScreenX(),event.getScreenY());event.consume();});
                if(!empty&&e!=null){
                    var row=FileBrowserUi.row(FileBrowserUi.glyph(e.title(),e.folder,18,ui),e.title(),null);
                    fit(row,0);
                    var cells=new HBox(row);cells.setAlignment(Pos.CENTER_LEFT);
                    String type=e.folder?"Папка":e.title().lastIndexOf('.')>0?e.title().substring(e.title().lastIndexOf('.')+1).toUpperCase(Locale.ROOT):"Файл";
                    String date=e.modified==0?"—":java.time.Instant.ofEpochMilli(e.modified).atZone(java.time.ZoneId.systemDefault()).toLocalDate().format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy"));
                    String[] values={e.title(),type,e.folder||e.size<0?"—":FxWorkspace.formatSize(e.size),date};
                    for(int i=1;i<4;i++){Label l=new Label(values[i]);l.getStyleClass().add("muted");fit(l,i);cells.getChildren().add(l);}
                    if(location!=null&&location.recent()){
                        Label path=new Label(Objects.toString(e.path.getParent(),""));path.getStyleClass().add("muted");path.setMinWidth(0);
                        path.maxWidthProperty().bind(list.widthProperty().subtract(45));setGraphic(new VBox(2,cells,path));
                    }else setGraphic(cells);
                    setTooltip(new Tooltip(e.path.toString()));
                }
                setOnMouseClicked(empty||e==null?null:event->{if(event.getButton()==MouseButton.PRIMARY&&event.getClickCount()==2)activate(e);});
            }
        });
        list.getSelectionModel().getSelectedItems().addListener((javafx.collections.ListChangeListener<Entry>)c->update());
        list.addEventFilter(KeyEvent.KEY_PRESSED,e->{
            if(e.getCode()==KeyCode.ENTER){e.consume();activate(list.getSelectionModel().getSelectedItem());}
            else if(e.getCode()==KeyCode.BACK_SPACE){e.consume();up.fire();}
            else if(e.isShortcutDown()&&e.getCode()==KeyCode.A){list.getSelectionModel().selectAll();e.consume();}
        });
        search.setPromptText("Поиск в папке");search.setPrefColumnCount(14);search.textProperty().addListener((o,a,b)->filter());
        address.setOnAction(e->{try{String value=address.getText().strip();
            if(value.isEmpty()||location.computer()&&value.equals("Этот компьютер")||location.recent()&&value.equals("Недавние"))return;
            open(folder.resolve(value));}catch(InvalidPathException ex){status.setText("Проверьте адрес папки");}});
        address.setMinWidth(0);trail.setFitToHeight(true);trail.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        trail.setVbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);trail.setMinWidth(0);trail.getStyleClass().add("breadcrumb-bar");
        crumbs.setAlignment(Pos.CENTER_LEFT);StackPane addressBox=new StackPane(trail,address);
        addressBox.getStyleClass().add("address-active");addressBox.setMinWidth(0);HBox.setHgrow(addressBox,Priority.ALWAYS);
        Button edit=new Button("",Icons.icon("pencil",16));edit.setAccessibleText("Ввести адрес");edit.setOnAction(e->editAddress(true));
        address.setOnKeyPressed(e->{if(e.getCode()==KeyCode.ESCAPE){editAddress(false);e.consume();}});
        pane.addEventFilter(KeyEvent.KEY_PRESSED,e->{
            if(e.isShortcutDown()&&e.getCode()==KeyCode.L){editAddress(true);e.consume();}
            else if(e.isShortcutDown()&&e.getCode()==KeyCode.F){search.requestFocus();search.selectAll();e.consume();}
            else if(e.getCode()==KeyCode.F5){load(location);e.consume();}
            else if(e.isAltDown()&&e.getCode()==KeyCode.LEFT){previous.fire();e.consume();}
            else if(e.isAltDown()&&e.getCode()==KeyCode.RIGHT){next.fire();e.consume();}
            else if(e.isAltDown()&&e.getCode()==KeyCode.UP){up.fire();e.consume();}
        });
        previous.setOnAction(e->{if(!back.isEmpty()){forward.push(location);load(back.pop());}});
        next.setOnAction(e->{if(!forward.isEmpty()){back.push(location);load(forward.pop());}});
        up.setOnAction(e->{if(folder.getParent()==null)navigate(new Location(folder,false,true));else open(folder.getParent());});
        var places=new VBox(5);places.getStyleClass().add("file-places");places.setMinWidth(0);
        var home=Path.of(System.getProperty("user.home"));
        place(places,"Орбита",root);place(places,"Домашняя папка",home);
        for(String name:List.of("Desktop","Downloads","Documents","Pictures")){
            Path path=home.resolve(name);if(Files.isDirectory(path))place(places,switch(name){case "Desktop"->"Рабочий стол";case "Downloads"->"Загрузки";case "Pictures"->"Изображения";default->"Документы";},path);
        }
        Button pc=new Button("Этот компьютер",Icons.icon("monitor",16));pc.setId("picker-computer");pc.setMaxWidth(Double.MAX_VALUE);
        pc.setOnAction(e->navigate(new Location(folder,false,true)));places.getChildren().addAll(pc,driveLinks);
        updateDrives(java.util.stream.StreamSupport.stream(FileSystems.getDefault().getRootDirectories().spliterator(),false).toList());
        devices.setFitToWidth(true);devices.setMinSize(0,0);devices.setId("picker-devices");
        poll.getKeyFrames().add(new javafx.animation.KeyFrame(javafx.util.Duration.seconds(3),e->probeDevices()));
        poll.setCycleCount(javafx.animation.Animation.INDEFINITE);
        var files=selectionLayer(list);VBox.setVgrow(files,Priority.ALWAYS);
        HBox header=FileBrowserUi.header();
        for(int i=0;i<4;i++){
            int index=i;Button b=new Button();headings[i]=b;b.setId("picker-column-"+i);
            b.getStyleClass().add("file-column-title");fit(b,i);header.getChildren().add(b);
            b.setOnAction(e->{reverse=sortIndex==index&&!reverse;sortIndex=index;filter();});
        }
        VBox table=new VBox(4,header,files);table.setMinSize(0,0);
        var tiles=new ItemTiles<Entry>(list.getItems(),list.getSelectionModel(),Math.round(unit*4.6),Math.round(unit*4.6),e->{
            Label caption=new Label(e.path.getFileName().toString());caption.setWrapText(true);caption.setTooltip(new Tooltip(caption.getText()));
            var tile=new VBox(5,FileBrowserUi.glyph(e.title(),e.folder,(int)unit,ui),caption);tile.setAlignment(Pos.CENTER);return tile;
        },this::context,this::activate,(node,item)->ui.motion().hover(node));
        tiles.addEventFilter(KeyEvent.KEY_PRESSED,e->{
            if(e.getCode()==KeyCode.BACK_SPACE){up.fire();e.consume();}
        });
        views.getChildren().setAll(table,tiles);views.setMinSize(0,0);
        views.getStyleClass().add("file-surface");
        var browser=new StackPane(views,devices);browser.setMinSize(0,0);
        gridMode=prefs.getBoolean("tiles",false);
        Consumer<Boolean> switchTo=grid->{
            gridMode=grid;tiles.active(grid);table.setVisible(!grid);table.setManaged(!grid);
            if(grid)tiles.revealSelection();
            else if(list.getSelectionModel().getSelectedIndex()>=0)list.scrollTo(list.getSelectionModel().getSelectedIndex());
        };
        ViewModeSwitch modes=new ViewModeSwitch(gridMode,ui.motion()::enabled,grid->{
            switchTo.accept(grid);prefs.putBoolean("tiles",grid);
            if(grid)tiles.focusSelection();else list.requestFocus();
        });switchTo.accept(gridMode);
        MenuButton sort=new MenuButton("",Icons.icon("arrow-down-up",18));sort.setAccessibleText("Сортировка");
        for(int i=0;i<4;i++){int index=i;MenuItem item=new MenuItem(columns[i]);item.setOnAction(e->headings[index].fire());sort.getItems().add(item);}
        MorphMenuSkin.install(sort,ui.theme(),ui.motion());
        // Menu overlays require a Pane root that allows unmanaged children.
        Button inspect=new Button("Просмотр",Icons.icon("eye",16));inspect.setVisible(preview!=null);inspect.setManaged(preview!=null);
        inspect.disableProperty().bind(list.getSelectionModel().selectedItemProperty().map(Entry::folder).orElse(true));
        inspect.setOnAction(e->{Entry entry=list.getSelectionModel().getSelectedItem();if(entry!=null&&!entry.folder)preview.accept(entry.path);});
        if(!recent.isEmpty()&&(mode==Mode.OPEN||mode==Mode.MULTIPLE)){
            Button history=new Button("Недавние",Icons.icon("history",16));history.setMaxWidth(Double.MAX_VALUE);
            history.setOnAction(e->navigate(new Location(folder,true)));
            places.getChildren().addFirst(history);
        }
        ScrollPane shortcuts=new ScrollPane(places);shortcuts.setFitToWidth(true);shortcuts.setMinWidth(0);shortcuts.prefWidthProperty().bind(pane.widthProperty().multiply(.23));
        var body=new HBox(12,shortcuts,browser);HBox.setHgrow(body.getChildren().getLast(),Priority.ALWAYS);VBox.setVgrow(body,Priority.ALWAYS);
        var controls=new FlowPane(6,6,sort,modes,inspect,search);
        sort.disableProperty().bind(devices.visibleProperty());modes.disableProperty().bind(devices.visibleProperty());
        search.disableProperty().bind(devices.visibleProperty());
        name.setPromptText("Имя файла");name.setManaged(mode==Mode.SAVE);name.setVisible(name.isManaged());
        name.textProperty().addListener((o,a,b)->update());
        list.getSelectionModel().selectedItemProperty().addListener((o,a,b)->{if(mode==Mode.SAVE&&b!=null&&!b.folder)name.setText(b.path.getFileName().toString());});
        pane.setContent(new VBox(9,new HBox(5,previous,next,up,addressBox,edit),controls,body,name,status));
        pane.lookupButton(accept).addEventFilter(javafx.event.ActionEvent.ACTION,e->{
            if(mode!=Mode.SAVE)return;
            var filesToSave=selected();if(filesToSave.isEmpty()){e.consume();return;}
            var path=filesToSave.getFirst();
            if(Files.isSymbolicLink(path)||Files.isDirectory(path)){status.setText("Выберите другое имя файла");e.consume();return;}
            if(Files.exists(path)){
                Alert confirm=new Alert(Alert.AlertType.CONFIRMATION,"Заменить файл «"+path.getFileName()+"»?",ButtonType.YES,ButtonType.CANCEL);
                confirm.initOwner(pane.getScene().getWindow());
                if(confirm.showAndWait().orElse(ButtonType.CANCEL)!=ButtonType.YES)e.consume();
            }
        });
        dialog.setResultConverter(b->b==accept?selected():List.of());
        open(Files.isDirectory(initial)?initial:root);
    }
    private void place(VBox places,String name,Path path){
        placesByPath.put(path,name);Button b=new Button(name,Icons.icon("folder",16));b.setMaxWidth(Double.MAX_VALUE);b.setAlignment(Pos.CENTER_LEFT);b.setOnAction(e->open(path));places.getChildren().add(b);
    }
    private void activate(Entry e){if(e!=null){if(e.folder)open(e.path);else ((Button)dialog.getDialogPane().lookupButton(accept)).fire();}}
    private List<Path> selected(){
        if(!ready||location==null||location.computer())return List.of();
        var entry=list.getSelectionModel().getSelectedItem();
        if(mode==Mode.DIRECTORY)return List.of(entry!=null&&entry.folder?entry.path:folder);
        if(mode==Mode.SAVE){var path=destination(folder,name.getText());return path==null?List.of():List.of(path);}
        return list.getSelectionModel().getSelectedItems().stream().filter(e->!e.folder).map(Entry::path).toList();
    }
    private void update(){
        if(location!=null&&location.computer()){status.setText("Этот компьютер");dialog.getDialogPane().lookupButton(accept).setDisable(true);return;}
        int n=selected().size();status.setText(n==0||mode==Mode.DIRECTORY||mode==Mode.SAVE?"Элементов в папке: "+list.getItems().size():"Выбрано файлов: "+n);
        if(n>0&&mode!=Mode.DIRECTORY&&mode!=Mode.SAVE){
            var chosen=list.getSelectionModel().getSelectedItems().stream().filter(e->!e.folder).toList();
            if(chosen.stream().allMatch(e->e.size>=0))status.setText(status.getText()+" · "+FxWorkspace.formatSize(chosen.stream().mapToLong(Entry::size).sum()));
        }
        dialog.getDialogPane().lookupButton(accept).setDisable(n==0);
    }
    private void filter(){
        String q=search.getText().strip().toLowerCase(Locale.ROOT);
        for(int i=0;i<4;i++)FileBrowserUi.sortTitle(headings[i],columns[i],sortIndex==i,reverse);
        Comparator<Entry> order=Comparator.comparing(Entry::file,FxWorkspace.fileComparator(columns[sortIndex],reverse));
        var selection=list.getSelectionModel();
        var keep=new HashSet<>(selection.getSelectedItems());
        var visible=entries.stream().filter(e->e.folder||mode!=Mode.DIRECTORY&&matches(e.path.getFileName().toString(),patterns))
            .filter(e->e.path.getFileName().toString().toLowerCase(Locale.ROOT).contains(q)).sorted(order).toList();
        if(!visible.equals(list.getItems())){
            selection.clearSelection();
            list.getItems().setAll(visible);
            for(int i=0;i<visible.size();i++)if(keep.contains(visible.get(i)))selection.select(i);
        }
        update();
    }
    private void open(Path path){
        if(path!=null)navigate(new Location(path.toAbsolutePath().normalize(),false));
    }
    private void navigate(Location target){
        if(!target.equals(location)){
            if(location!=null)back.push(location);
            forward.clear();
        }
        load(target);
    }
    private void load(Location destination){
        ready=false;long run=++revision;if(worker!=null)worker.interrupt();
        location=destination;folder=destination.directory();Path target=folder;
        previous.setDisable(back.isEmpty());next.setDisable(forward.isEmpty());
        up.setDisable(destination.recent()||destination.computer());
        poll.stop();devices.setVisible(destination.computer());devices.setManaged(destination.computer());
        views.setVisible(!destination.computer());views.setManaged(!destination.computer());
        refreshTrail();
        address.setText(destination.computer()?"Этот компьютер":destination.recent()?"Недавние":folder.toString());
        entries=List.of();search.clear();filter();
        if(destination.computer()){computer.getChildren().clear();probeDevices();poll.playFromStart();return;}
        if(destination.recent()){
            entries=recent.stream().filter(p->p.getFileName()!=null).distinct().map(p->new Entry(p,false)).toList();
            list.setPlaceholder(new Label("Файлы не найдены"));ready=true;filter();return;
        }
        list.setPlaceholder(new Label("Открытие папки…"));
        worker=Thread.ofVirtual().start(()->{
            try(var paths=Files.newDirectoryStream(target)){
                List<Entry> result=new ArrayList<>();
                for(Path f:paths){if(Thread.interrupted())return;if(f.getFileName().toString().equals(".journal"))continue;
                    try{
                        var attrs=Files.readAttributes(f,java.nio.file.attribute.BasicFileAttributes.class);
                        if(attrs.isDirectory()||attrs.isRegularFile())result.add(new Entry(f,attrs.isDirectory(),attrs.size(),attrs.lastModifiedTime().toMillis()));
                    }catch(java.io.IOException|SecurityException ignored){}}

                Platform.runLater(()->{if(run==revision){ready=true;entries=result;list.setPlaceholder(new Label("Файлы не найдены"));filter();ui.motion().folder(views,1);}});
            }catch(Exception failure){Platform.runLater(()->{if(run==revision)list.setPlaceholder(new Label("Папка недоступна. Проверьте адрес или права доступа."));});}
        });
    }
    /** Kept for callers and tests; selection updates are shared with other views. */
    static void applySelection(MultipleSelectionModel<?> model,SortedSet<Integer> target){
        RangeSelection.applySelection(model,target);
    }

    static StackPane selectionLayer(ListView<?> view){
        StackPane layer=new StackPane(view);layer.setMinHeight(0);
        RangeSelection.install(layer,view,view.getSelectionModel(),()->{
            Map<Integer,Node> rows=new HashMap<>();
            for(Node node:view.lookupAll(".list-cell"))
                if(node instanceof ListCell<?> cell&&!cell.isEmpty()&&cell.isVisible())rows.put(cell.getIndex(),cell);
            return rows;
        });
        return layer;
    }
    private void fit(Region node,int index){FileBrowserUi.column(node,index,list,dialog.getDialogPane(),ui.theme());}
    private ContextMenu context(Entry entry){
        ContextMenu menu=new AnimatedContextMenu();
        MenuItem open=new MenuItem(entry.folder?"Открыть папку":"Выбрать");
        open.setOnAction(e->{if(!list.getSelectionModel().getSelectedItems().contains(entry))list.getSelectionModel().clearAndSelect(list.getItems().indexOf(entry));activate(entry);});
        menu.getItems().add(open);
        if(!entry.folder&&preview!=null){
            MenuItem inspect=new MenuItem("Просмотр",Icons.icon("eye",16));inspect.setOnAction(e->preview.accept(entry.path));menu.getItems().add(inspect);
        }
        MenuItem copy=new MenuItem("Копировать путь",Icons.icon("copy",16));
        copy.setOnAction(e->{ClipboardContent data=new ClipboardContent();data.putString(entry.path.toString());Clipboard.getSystemClipboard().setContent(data);});
        menu.getItems().add(copy);return menu;
    }
    private void editAddress(boolean edit){
        trail.setVisible(!edit);trail.setManaged(!edit);address.setManaged(edit);address.setVisible(edit);
        if(edit){address.setText(folder.toString());address.requestFocus();address.selectAll();}
    }
    private void refreshTrail(){
        editAddress(false);crumbs.getChildren().clear();
        if(location.recent()||location.computer()){
            crumbs.getChildren().add(new Label(location.recent()?"Недавние":"Этот компьютер"));return;
        }
        Path base=folder.startsWith(workspace)?workspace:folder.getRoot();
        Deque<Path> chain=new ArrayDeque<>();
        for(Path p=folder;p!=null;p=p.getParent()){chain.addFirst(p);if(p.equals(base))break;}
        for(Path dest:chain){
            String label=dest.equals(workspace)?"Орбита":dest.getFileName()==null?dest.toString():dest.getFileName().toString();
            Button name=new Button(label);name.setTooltip(new Tooltip(dest.toString()));name.setOnAction(e->open(dest));
            MenuButton arrow=new MenuButton();arrow.getItems().add(new MenuItem("Загрузка…"));
            arrow.setOnShowing(e->{
                long generation=revision;
                arrow.getItems().setAll(new MenuItem("Загрузка…"));
                Thread.ofVirtual().start(()->{
                    List<Path> dirs;
                    try(var paths=Files.list(dest)){
                        dirs=paths.filter(p->!p.getFileName().toString().equals(".journal")&&Files.isDirectory(p)).sorted().toList();
                    }catch(Exception ex){dirs=null;}
                    var result=dirs;
                    Platform.runLater(()->{
                        if(generation!=revision||!arrow.isShowing())return;
                        List<MenuItem> items=new ArrayList<>();
                        if(result!=null)for(Path p:result){
                            MenuItem item=new MenuItem(p.getFileName().toString());item.setOnAction(a->open(p));items.add(item);
                        }
                        if(items.isEmpty()){MenuItem empty=new MenuItem(result==null?"Папка недоступна":"Нет вложенных папок");empty.setDisable(true);items.add(empty);}
                        arrow.getItems().setAll(items);
                    });
                });
            });
            crumbs.getChildren().add(FileBrowserUi.segment(name,arrow,ui.theme(),ui.motion()));
        }
        Platform.runLater(()->trail.setHvalue(trail.getHmax()));
    }
    private void updateDrives(List<Path> roots){
        driveLinks.getChildren().clear();
        for(Path path:roots){
            Button link=new Button(path.toString(),Icons.icon("hard-drive",16));link.setMaxWidth(Double.MAX_VALUE);
            link.setOnAction(e->open(path));driveLinks.getChildren().add(link);
        }
    }
    private record Disk(Path root,long total,long free){}
    private List<Disk> lastDisks=List.of();
    private void probeDevices(){
        if(probing||!location.computer())return;
        probing=true;long request=++deviceRequest;
        Thread.ofVirtual().start(()->{
            List<Disk> disks=new ArrayList<>();
            try{
                for(Path p:FileSystems.getDefault().getRootDirectories()){
                    try{var store=Files.getFileStore(p);disks.add(new Disk(p,store.getTotalSpace(),store.getUsableSpace()));}
                    catch(Exception ex){disks.add(new Disk(p,-1,-1));}
                }
            }finally{
                Platform.runLater(()->{
                    probing=false;
                    if(request!=deviceRequest||!location.computer()||!computer.getChildren().isEmpty()&&lastDisks.equals(disks))return;
                    var roots=disks.stream().map(Disk::root).toList();
                    if(!lastDisks.stream().map(Disk::root).toList().equals(roots))updateDrives(roots);
                    lastDisks=List.copyOf(disks);
                    computer.getChildren().setAll(new Label("Папки"));
                    FlowPane folders=new FlowPane(8,8);
                    placesByPath.forEach((p,title)->{
                        Button b=new Button(title,Icons.icon("folder",18));b.setOnAction(e->open(p));folders.getChildren().add(b);
                    });
                    computer.getChildren().addAll(folders,new Label("Устройства и диски"));
                    for(var disk:disks){
                        String space=disk.total>0?FxWorkspace.formatSize(disk.free)+" свободно из "+FxWorkspace.formatSize(disk.total):"Нет данных о размере";
                        VBox info=new VBox(5,new Label(disk.root+"    "+space));
                        if(disk.total>0){ProgressBar usage=new ProgressBar(Math.clamp(1.0-(double)disk.free/disk.total,0,1));usage.setMaxWidth(Double.MAX_VALUE);info.getChildren().add(usage);}
                        Button drive=new Button("",new HBox(10,Icons.icon("hard-drive",22),info));drive.setMaxWidth(Double.MAX_VALUE);
                        drive.setAlignment(Pos.CENTER_LEFT);drive.setAccessibleText(disk.root+" "+space);drive.setOnAction(e->open(disk.root));computer.getChildren().add(drive);
                    }
                });
            }
        });
    }
}
