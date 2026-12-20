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
    private record Entry(Path path,boolean folder) {}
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
            if(pane.getWidth()>360){width=pane.getWidth();height=pane.getHeight();}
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

    private record Location(Path directory,boolean recent) {}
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
        var pane=dialog.getDialogPane();pane.getButtonTypes().addAll(accept,new ButtonType(UiLanguage.text("Отмена"),ButtonBar.ButtonData.CANCEL_CLOSE));pane.setPrefSize(width,height);
        pane.lookupButton(accept).setDisable(true);
        list.setId("orbita-file-list");list.getSelectionModel().setSelectionMode(mode==Mode.MULTIPLE?SelectionMode.MULTIPLE:SelectionMode.SINGLE);
        list.setCellFactory(v->new ListCell<>(){
            protected void updateItem(Entry e,boolean empty){
                super.updateItem(e,empty);setText(empty||e==null?null:e.path.getFileName().toString());
                setGraphic(empty||e==null?null:Icons.icon(e.folder?"folder":"file-text",18));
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
            if(value.isEmpty()||location.recent()&&value.equals("Недавние"))return;
            open(folder.resolve(value));}catch(InvalidPathException ex){status.setText("Проверьте адрес папки");}});
        HBox.setHgrow(address,Priority.ALWAYS);address.setMinWidth(80);
        previous.setOnAction(e->{if(!back.isEmpty()){forward.push(location);load(back.pop());}});
        next.setOnAction(e->{if(!forward.isEmpty()){back.push(location);load(forward.pop());}});
        up.setOnAction(e->{if(folder!=null)open(folder.getParent());});
        var places=new VBox(5);places.setPrefWidth(175);places.setMinWidth(120);
        var home=Path.of(System.getProperty("user.home"));
        place(places,"Орбита",root);place(places,"Домашняя папка",home);
        for(String name:List.of("Desktop","Downloads","Documents")){
            Path path=home.resolve(name);if(Files.isDirectory(path))place(places,switch(name){case "Desktop"->"Рабочий стол";case "Downloads"->"Загрузки";default->"Документы";},path);
        }
        for(Path path:FileSystems.getDefault().getRootDirectories())place(places,path.toString(),path);
        var files=selectionLayer(list);
        var tiles=new ItemTiles<Entry>(list.getItems(),list.getSelectionModel(),140,95,e->{
            Label caption=new Label(e.path.getFileName().toString());caption.setWrapText(true);caption.setTooltip(new Tooltip(caption.getText()));
            var tile=new VBox(5,Icons.icon(e.folder?"folder":"file-text",26),caption);tile.setAlignment(Pos.CENTER);return tile;
        },null,this::activate,null);
        tiles.addEventFilter(KeyEvent.KEY_PRESSED,e->{
            if(e.getCode()==KeyCode.BACK_SPACE){up.fire();e.consume();}
        });
        var views=new StackPane(files,tiles);views.setMinSize(0,0);
        Button sort=new Button("Имя ↑");sort.setOnAction(e->{reverse=!reverse;sort.setText(reverse?"Имя ↓":"Имя ↑");filter();});
        ToggleButton grid=new ToggleButton("Плитки",Icons.icon("layout-grid",16));
        grid.setOnAction(e->{tiles.active(grid.isSelected());files.setVisible(!grid.isSelected());files.setManaged(!grid.isSelected());
            if(grid.isSelected())tiles.focusSelection();
            else {list.requestFocus();int i=list.getSelectionModel().getSelectedIndex();if(i>=0)list.scrollTo(i);}});
        Button inspect=new Button("Просмотр",Icons.icon("eye",16));inspect.setVisible(preview!=null);inspect.setManaged(preview!=null);
        inspect.disableProperty().bind(list.getSelectionModel().selectedItemProperty().map(Entry::folder).orElse(true));
        inspect.setOnAction(e->{Entry entry=list.getSelectionModel().getSelectedItem();if(entry!=null&&!entry.folder)preview.accept(entry.path);});
        if(!recent.isEmpty()&&(mode==Mode.OPEN||mode==Mode.MULTIPLE)){
            Button history=new Button("Недавние",Icons.icon("history",16));history.setMaxWidth(Double.MAX_VALUE);
            history.setOnAction(e->navigate(new Location(folder,true)));
            places.getChildren().addFirst(history);
        }
        ScrollPane shortcuts=new ScrollPane(places);shortcuts.setFitToWidth(true);shortcuts.setPrefWidth(185);shortcuts.setMinWidth(100);
        var body=new HBox(12,shortcuts,views);HBox.setHgrow(body.getChildren().getLast(),Priority.ALWAYS);VBox.setVgrow(body,Priority.ALWAYS);
        var controls=new FlowPane(6,6,sort,grid,inspect,search);
        name.setPromptText("Имя файла");name.setManaged(mode==Mode.SAVE);name.setVisible(name.isManaged());
        name.textProperty().addListener((o,a,b)->update());
        list.getSelectionModel().selectedItemProperty().addListener((o,a,b)->{if(mode==Mode.SAVE&&b!=null&&!b.folder)name.setText(b.path.getFileName().toString());});
        pane.setContent(new VBox(9,new HBox(5,previous,next,up,address),controls,body,name,status));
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
        Button b=new Button(name,Icons.icon("folder",16));b.setMaxWidth(Double.MAX_VALUE);b.setAlignment(Pos.CENTER_LEFT);b.setOnAction(e->open(path));places.getChildren().add(b);
    }
    private void activate(Entry e){if(e!=null){if(e.folder)open(e.path);else ((Button)dialog.getDialogPane().lookupButton(accept)).fire();}}
    private List<Path> selected(){
        if(!ready)return List.of();
        var entry=list.getSelectionModel().getSelectedItem();
        if(mode==Mode.DIRECTORY)return List.of(entry!=null&&entry.folder?entry.path:folder);
        if(mode==Mode.SAVE){var path=destination(folder,name.getText());return path==null?List.of():List.of(path);}
        return list.getSelectionModel().getSelectedItems().stream().filter(e->!e.folder).map(Entry::path).toList();
    }
    private void update(){
        int n=selected().size();status.setText(n==0||mode==Mode.DIRECTORY||mode==Mode.SAVE?"Элементов в папке: "+list.getItems().size():"Выбрано файлов: "+n);
        dialog.getDialogPane().lookupButton(accept).setDisable(n==0);
    }
    private void filter(){
        String q=search.getText().strip().toLowerCase(Locale.ROOT);
        Comparator<Entry> order=Comparator.comparing(Entry::folder).reversed().thenComparing(e->e.path.getFileName().toString(),reverse?String.CASE_INSENSITIVE_ORDER.reversed():String.CASE_INSENSITIVE_ORDER);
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
        up.setDisable(destination.recent()||folder.getParent()==null);
        address.setText(destination.recent()?"Недавние":folder.toString());
        entries=List.of();search.clear();filter();
        if(destination.recent()){
            entries=recent.stream().filter(p->p.getFileName()!=null).distinct().map(p->new Entry(p,false)).toList();
            list.setPlaceholder(new Label("Файлы не найдены"));ready=true;filter();return;
        }
        list.setPlaceholder(new Label("Открытие папки…"));
        worker=Thread.ofVirtual().start(()->{
            try(var paths=Files.newDirectoryStream(target)){
                List<Entry> result=new ArrayList<>();
                for(Path f:paths){if(Thread.interrupted())return;if(f.getFileName().toString().equals(".journal"))continue;
                    boolean dir=Files.isDirectory(f);if(dir||Files.isRegularFile(f))result.add(new Entry(f,dir));}
                result.sort(Comparator.comparing(Entry::folder).reversed().thenComparing(e->e.path.getFileName().toString(),String.CASE_INSENSITIVE_ORDER));
                Platform.runLater(()->{if(run==revision){ready=true;entries=result;list.setPlaceholder(new Label("Файлы не найдены"));filter();}});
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
}
