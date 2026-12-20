package workspace;

import javafx.application.Platform;
import javafx.collections.ListChangeListener;
import javafx.scene.Node;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import jfx.incubator.scene.control.richtext.TextPos;
import jfx.incubator.scene.control.richtext.model.StyleAttributeMap;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

class UiAnimationRegressionTest {
    private static final Theme THEME=new Theme(1,"Test","#181818","#252525","#333333","#eeeeee","#aaaaaa","#888888",8,14);
    @Test void navigationAndViewSwitchFollowDensity() throws Exception {
        fx(()->{
            var modes=new ViewModeSwitch(true,()->false,v->{});
            HBox nav=new HBox(6,new Button("A"),modes);nav.setId("file-navigation");
            var root=new VBox(nav);Stage stage=display(root);
            try {
                for(var t:List.of(Theme.GRAPHITE,Theme.LIGHT,THEME))for(var d:UiDensity.values()){
                    root.setStyle(t.css());d.apply(root);root.getStylesheets().setAll(t.radiusStylesheet());
                    root.applyCss();root.layout();
                    assertEquals(javafx.scene.paint.Color.TRANSPARENT,fill(nav));
                    assertEquals(nav.getChildren().getFirst().getLayoutBounds().getHeight(),modes.getHeight(),1);
                    assertEquals(modes.grid.getHeight(),modes.grid.getWidth(),1);
                    assertEquals(modes.getWidth(),modes.grid.getWidth()+modes.list.getWidth()+3,1);
                    for(var button:List.of(modes.list,modes.grid)){
                        button.fire();root.applyCss();root.layout();
                        var indicator=modes.lookup(".view-mode-indicator");
                        assertEquals(button.localToScene(button.getLayoutBounds()).getCenterX(),indicator.localToScene(indicator.getLayoutBounds()).getCenterX(),1);
                    }
                }
            } finally {stage.close();}
            return null;
        });
    }
    @Test void clickTaskMarkerAndReopen() throws Exception {
        fx(()->{
            NoteEditor editor=new NoteEditor("☐ first\n☐ second","",()->{});
            VBox root=new VBox(editor);Stage stage=display(root);
            try {
                root.applyCss();root.layout();
                var boxes=editor.lookupAll(".note-task").stream().map(CheckBox.class::cast)
                    .sorted(Comparator.comparingDouble(b->b.localToScene(b.getLayoutBounds()).getCenterY())).toList();
                assertEquals(2,boxes.size());
                CheckBox box=boxes.getLast();
                assertEquals(javafx.scene.Cursor.HAND,box.getCursor());
                assertNotNull(box.lookup(".pack-check-mark"));
                var bounds=box.localToScene(box.getLayoutBounds());
                assertTrue(bounds.getWidth()>=14);
                var mouse=javafx.scene.input.MouseButton.PRIMARY;
                for(var type:List.of(javafx.scene.input.MouseEvent.MOUSE_PRESSED,javafx.scene.input.MouseEvent.MOUSE_RELEASED,javafx.scene.input.MouseEvent.MOUSE_CLICKED)){
                    box.fireEvent(new javafx.scene.input.MouseEvent(type,bounds.getCenterX(),bounds.getCenterY(),0,0,mouse,1,
                        false,false,false,false,type==javafx.scene.input.MouseEvent.MOUSE_PRESSED,false,false,false,false,true,
                        new javafx.scene.input.PickResult(box,bounds.getCenterX(),bounds.getCenterY())));
                }
                assertEquals("☐ first\n☑ second",editor.getText());
                NoteEditor copy=new NoteEditor(editor.getText(),editor.rich(),()->{});
                root.getChildren().setAll(copy);root.applyCss();root.layout();
                var checked=(CheckBox)copy.lookup(".note-task:selected");
                assertNotNull(checked);assertTrue(checked.lookup(".pack-check-mark").isVisible());
                checked.fire();assertEquals("☐ first\n☐ second",copy.getText());
                copy.undo();assertEquals(editor.getText(),copy.getText());
            } finally {stage.close();}
            return null;
        });
    }
    @Test void responsiveFileColumnsShareAvailableSpace() throws Exception {
        fx(()->{
            ListView<String> list=new ListView<>();
            HBox header=FileBrowserUi.header();
            var root=new VBox(header,list);
            for(int i=0;i<4;i++){
                var title=new Button();header.getChildren().add(title);
                FileBrowserUi.column(title,i,list,root,()->THEME);
            }
            for(var density:UiDensity.values()){
                density.apply(root);
                for(int width:new int[]{280,480,620,960}){
                    list.resize(width,300);
                    double sum=header.getChildren().stream().mapToDouble(n->((Region)n).getPrefWidth()).sum();
                    assertEquals(width-Math.ceil(density.controlHeight(THEME.fontSize())*1.35),sum,.01);
                    assertTrue(header.getChildren().getFirst().isManaged());
                    if(width==280)assertFalse(header.getChildren().getLast().isManaged());
                    if(width==960)assertTrue(header.getChildren().stream().allMatch(Node::isManaged));
                }
            }
            return null;
        });
    }
    @Test void computerNavigationAndDriveDiscovery() throws Exception {
        OrbitaFiles picker=fx(()->{
            var p=new OrbitaFiles();
            var build=OrbitaFiles.class.getDeclaredMethod("build",Path.class,Path.class);
            build.setAccessible(true);build.invoke(p,temp,temp);
            Dialog<?> d=(Dialog<?>)field(p,"dialog");d.show();
            var pane=d.getDialogPane();pane.applyCss();pane.layout();
            MenuButton arrow=(MenuButton)pane.lookup(".breadcrumb-arrow");
            arrow.show();assertTrue(arrow.isShowing());arrow.hide();
            ((Button)pane.lookup("#picker-computer")).fire();
            assertTrue(pane.lookup("#picker-devices").isVisible());
            assertTrue(pane.lookupButton((ButtonType)field(p,"accept")).isDisabled());
            return p;
        });
        try {
            long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
            while(fx(()->((VBox)field(picker,"computer")).getChildren().isEmpty())&&System.nanoTime()<end)Thread.sleep(20);
            fx(()->{
                VBox pc=(VBox)field(picker,"computer");
                assertTrue(pc.getChildren().stream().anyMatch(n->n instanceof Button b&&b.getAccessibleText().startsWith(temp.getRoot().toString())));
                ((Button)field(picker,"previous")).fire();
                assertEquals(temp.toString(),((TextField)field(picker,"address")).getText());
                assertFalse(((ScrollPane)field(picker,"devices")).isVisible());return null;
            });
        } finally {fx(()->{((Dialog<?>)field(picker,"dialog")).close();return null;});}
    }
    private static Object fill(Region r){
        return r.getBackground()==null||r.getBackground().getFills().isEmpty()?javafx.scene.paint.Color.TRANSPARENT:r.getBackground().getFills().getFirst().getFill();
    }
    @Test void fileStatesAndHomeworkAcrossDensities() throws Exception {
        fx(()->{
            var rows=new ListView<String>();rows.getItems().addAll("a","b");FileBrowserUi.list(rows);rows.getStyleClass().add("zebra-list");
            var files=new ListView<String>();files.getStyleClass().addAll("submission-drop","zebra-list");files.getItems().add("a.txt");
            var answer=new TextArea();answer.getStyleClass().add("submission-response");
            var arrow=new MenuButton();
            var root=new VBox(FileBrowserUi.segment(new Button("Корень"),arrow,()->THEME,new MotionEngine()),rows,files,answer);
            root.getStyleClass().add("dialog-pane");
            Stage stage=display(root);
            try {
                for(Theme t:List.of(Theme.LIGHT,Theme.GRAPHITE,THEME))for(var density:UiDensity.values()){
                    root.setStyle(t.css());density.apply(root);root.getStylesheets().setAll(t.radiusStylesheet());root.applyCss();root.layout();
                    var hover=javafx.css.PseudoClass.getPseudoClass("hover");
                    var cells=rows.lookupAll(".list-cell").stream().filter(n->n instanceof ListCell<?> c&&!c.isEmpty()).map(Region.class::cast).toList();
                    assertEquals(2,cells.size());
                    cells.forEach(c->c.pseudoClassStateChanged(hover,false));root.applyCss();
                    var old=cells.stream().map(UiAnimationRegressionTest::fill).toList();
                    cells.forEach(c->c.pseudoClassStateChanged(hover,true));root.applyCss();
                    assertEquals(fill(cells.getFirst()),fill(cells.getLast()));
                    assertFalse(old.contains(fill(cells.getFirst())));
                    Region empty=(Region)files.lookupAll(".list-cell").stream().filter(n->n instanceof ListCell<?> c&&c.isEmpty()).findFirst().orElseThrow();
                    assertEquals(javafx.scene.paint.Color.TRANSPARENT,fill(empty));
                    assertEquals(javafx.scene.paint.Color.TRANSPARENT,fill((Region)answer.lookup(".content")));
                    assertEquals(t.radius(),answer.getBackground().getFills().getFirst().getRadii().getTopLeftHorizontalRadius(),.01);
                    Node icon=arrow.lookup(".morph-arrow");
                    assertEquals(arrow.localToScene(arrow.getLayoutBounds()).getCenterX(),icon.localToScene(icon.getLayoutBounds()).getCenterX(),1);
                }
            } finally {stage.hide();}
            return null;
        });
    }
    @TempDir Path temp;

    @BeforeAll static void startFx() throws Exception {
        CountDownLatch ready=new CountDownLatch(1);
        Platform.startup(()->{Platform.setImplicitExit(false);ready.countDown();});
        assertTrue(ready.await(15,TimeUnit.SECONDS));
    }
    private static <T> T fx(Callable<T> code) throws Exception {
        FutureTask<T> task=new FutureTask<>(code);Platform.runLater(task);
        return task.get(20,TimeUnit.SECONDS);
    }
    private static Stage display(Region root){
        Stage stage=new Stage();Scene scene=new Scene(root,800,600);
        root.setStyle(THEME.css());
        scene.getStylesheets().add(UiAnimationRegressionTest.class.getResource("jw.css").toExternalForm());
        stage.setScene(scene);stage.show();root.applyCss();root.layout();return stage;
    }
    @Test void marqueeKeepsUnchangedRowsSelected() throws Exception {
        fx(()->{
            ListView<Integer> list=new ListView<>();
            list.getItems().setAll(0,1,2,3,4);
            var model=list.getSelectionModel();model.setSelectionMode(SelectionMode.MULTIPLE);
            model.selectIndices(0,1,2);
            List<Integer> removed=new ArrayList<>();int[] changes={0};
            model.getSelectedIndices().addListener((ListChangeListener<Integer>)c->{changes[0]++;while(c.next())removed.addAll(c.getRemoved());});
            RangeSelection.applySelection(model,Set.of(1,2,3));
            assertEquals(Set.of(1,2,3),new HashSet<>(model.getSelectedIndices()));
            assertEquals(List.of(0),removed);
            int count=changes[0];RangeSelection.applySelection(model,Set.of(1,2,3));
            assertEquals(count,changes[0]);
            assertEquals(Set.of(0,1,2),RangeSelection.target(Set.of(0,1),Set.of(1,2),false));
            assertEquals(Set.of(0,2),RangeSelection.target(Set.of(0,1),Set.of(1,2),true));
            return null;
        });
    }
    @Test void disclosureRemeasuresContentAndCloses() throws Exception {
        fx(()->{
            MotionEngine motion=new MotionEngine();motion.configure(false,1);
            Region content=new Region();content.setPrefSize(100,100);
            InlineExpander exp=new InlineExpander("Comment",content,false,()->THEME,motion);
            VBox root=new VBox(exp);Stage stage=display(root);
            try {
                Button header=(Button)exp.lookup("#inline-expander-header");
                Region body=(Region)exp.lookup("#inline-expander-body");
                assertFalse(body.isManaged());header.fire();root.applyCss();root.layout();
                double before=body.getHeight();assertTrue(before>=100,"initial body: "+before);
                content.setPrefHeight(200);root.layout();
                assertTrue(body.getHeight()>=before+95,"resized body: "+body.getHeight());
                header.fire();root.layout();assertFalse(body.isManaged());assertFalse(body.isVisible());
            } finally {stage.close();motion.close();}
            return null;
        });
    }
    private static final class HoverRegion extends Region {
        void pointer(boolean value){setHover(value);}
    }
    @Test void disablingMotionStopsHoverAndResetsScale() throws Exception {
        HoverRegion n=fx(()->new HoverRegion());
        MotionEngine motion=fx(()->{var m=new MotionEngine();m.hover(n);n.pointer(true);return m;});
        try {
            // Wait for JavaFX pulses rather than testing only a manually assigned scale.
            long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(3);
            while(fx(n::getScaleX)<1.01 && System.nanoTime()<until)Thread.sleep(25);
            fx(()->{assertTrue(n.getScaleX()>1.01);motion.configure(false,1);assertEquals(1.0,n.getScaleX());assertEquals(1.0,n.getScaleY());return null;});
            Thread.sleep(180);
            fx(()->{assertEquals(1.0,n.getScaleX());return null;});
        } finally {fx(()->{motion.close();return null;});}
    }
    @Test void directorySelectionBarDoesNotMoveDuringMarquee() throws Exception {
        fx(()->{
            FxWorkspace app=new FxWorkspace();
            java.lang.reflect.Field barField=FxWorkspace.class.getDeclaredField("selectionBar");
            barField.setAccessible(true);HBox bar=(HBox)barField.get(app);bar.setVisible(false);bar.setManaged(false);
            java.lang.reflect.Field dragging=FxWorkspace.class.getDeclaredField("marqueeDragging");dragging.setAccessible(true);
            java.lang.reflect.Field tiles=FxWorkspace.class.getDeclaredField("tileMode");tiles.setAccessible(true);tiles.setBoolean(app,false);
            java.lang.reflect.Field filesField=FxWorkspace.class.getDeclaredField("files");filesField.setAccessible(true);
            @SuppressWarnings("unchecked") ListView<FxWorkspace.FileEntry> files=(ListView<FxWorkspace.FileEntry>)filesField.get(app);
            files.getItems().setAll(new FxWorkspace.FileEntry(temp.resolve("a.txt"),false,5,0),new FxWorkspace.FileEntry(temp.resolve("b.txt"),false,5,0));
            files.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
            var motionField=FxWorkspace.class.getDeclaredField("animations");motionField.setAccessible(true);
            MotionEngine motion=(MotionEngine)motionField.get(app);motion.configure(false,1);
            var apply=FxWorkspace.class.getDeclaredMethod("applyListMarqueeSelection",Set.class);apply.setAccessible(true);
            var finish=FxWorkspace.class.getDeclaredMethod("finishMarquee");finish.setAccessible(true);
            dragging.setBoolean(app,true);
            apply.invoke(app,Set.of(0,1));assertFalse(bar.isManaged(),"selection bar must not resize list while drawing");
            finish.invoke(app);assertTrue(bar.isManaged(),"show summary on release");
            dragging.setBoolean(app,true);apply.invoke(app,Set.of());assertTrue(bar.isManaged(),"keep summary layout while drawing");
            finish.invoke(app);assertFalse(bar.isManaged());
            motion.close();return null;
        });
    }
    @Test void existingSmallMenuFitsItsRowsAndDoesNotMoveNeighbor() throws Exception {
        fx(()->{
            MotionEngine motion=new MotionEngine();motion.configure(false,1);
            MenuButton menu=new MenuButton("Columns");
            menu.getItems().setAll(new CheckMenuItem("Name"),new CheckMenuItem("Date"),new CheckMenuItem("Type"));
            Button neighbor=new Button("Neighbor");
            HBox row=new HBox(8,menu,neighbor);VBox root=new VBox(row);MorphMenuSkin.install(menu,()->THEME,motion);
            Stage stage=display(root);
            try {
                double oldX=neighbor.localToScene(neighbor.getLayoutBounds()).getMinX();
                menu.requestFocus();menu.show();root.applyCss();root.layout();
                Region panel=(Region)root.lookup("#morph-dropdown-surface");
                assertNotNull(panel);panel.applyCss();panel.layout();
                Region items=(Region)panel.lookup(".morph-menu-items");assertNotNull(items);
                ScrollPane scroll=(ScrollPane)panel.lookup(".morph-menu-scroll");
                assertNotNull(scroll);assertEquals(3,items.getChildrenUnmodifiable().size());
                assertTrue(scroll.getViewportBounds().getHeight()+1>=items.prefHeight(items.getWidth()),"three rows must fit");
                assertTrue(panel.getHeight()-items.prefHeight(items.getWidth())<20,"no excessive empty space");
                assertEquals(oldX,neighbor.localToScene(neighbor.getLayoutBounds()).getMinX(),.1);
                menu.hide();assertNull(root.lookup("#morph-dropdown-surface"));
            } finally {MorphSurface.closeAll(stage.getScene());stage.close();motion.close();}
            return null;
        });
    }
    private static AcademicView academic(MotionEngine motion){
        return new AcademicView(motion,()->THEME,e->{throw new AssertionError(e);},id->{},p->{},page->{},d->{},r->{});
    }
    @SuppressWarnings("unchecked")
    private static ComboBox<String> mode(AcademicView view){return (ComboBox<String>)view.calendar().lookup("#calendar-view");}
    @Test void calendarPersistsViewPerWorkspaceAndAnimatesOnlyNavigation() throws Exception {
        fx(()->{
            Path first=temp.resolve("first"),second=temp.resolve("second");
            java.nio.file.Files.createDirectories(first);java.nio.file.Files.createDirectories(second);
            MotionEngine motion=new MotionEngine();AcademicView view=academic(motion);
            view.attach(first,List.of(),true);VBox root=new VBox(view.calendar());Stage stage=display(root);
            try {
                assertEquals("Месяц",mode(view).getValue());
                mode(view).setValue("Неделя");root.applyCss();root.layout();
                assertEquals("Неделя",mode(view).getValue());
                view.attach(second,List.of(),true);assertEquals("Месяц",mode(view).getValue());
                view.attach(first,List.of(),true);assertEquals("Неделя",mode(view).getValue());
                Button next=(Button)view.calendar().lookupAll(".button").stream().filter(n->n instanceof Button b&&"›".equals(b.getText())).findFirst().orElseThrow();
                next.fire();Node firstGrid=view.calendar().lookup("#calendar-grid");assertTrue(firstGrid.getTranslateX()>0);
                root.applyCss();root.layout();
                Button previous=(Button)view.calendar().lookupAll(".button").stream().filter(n->n instanceof Button b&&"‹".equals(b.getText())).findFirst().orElseThrow();
                previous.fire();Node newGrid=view.calendar().lookup("#calendar-grid");
                assertNotSame(firstGrid,newGrid);assertEquals(0,firstGrid.getTranslateX());assertTrue(newGrid.getTranslateX()<0);
                motion.configure(false,1);assertEquals(0,newGrid.getTranslateX());assertEquals(1,newGrid.getOpacity());
                view.sync(List.of());assertEquals(0,view.calendar().lookup("#calendar-grid").getTranslateX());
            } finally {view.close();stage.close();motion.close();}
            return null;
        });
    }
    @Test void menuTracksVisibilityAndNestedRows() throws Exception {
        fx(()->{
            MotionEngine motion=new MotionEngine();motion.configure(false,1);
            MenuButton menu=new MenuButton("Filter");
            Menu columns=new Menu("Columns");columns.getItems().add(new MenuItem("Name"));
            MenuItem optional=new MenuItem("Optional");
            menu.getItems().addAll(columns,new SeparatorMenuItem(),optional,new SeparatorMenuItem());
            MorphMenuSkin.install(menu,()->THEME,motion);
            VBox root=new VBox(menu);Stage stage=display(root);
            try {
                menu.requestFocus();menu.show();root.applyCss();root.layout();
                Region panel=(Region)root.lookup("#morph-dropdown-surface");
                VBox rows=(VBox)panel.lookup(".morph-menu-items");
                assertEquals(3,rows.getChildren().size());
                double initial=panel.getHeight();optional.setVisible(false);
                assertEquals(1,rows.getChildren().size());assertTrue(panel.getHeight()<initial);
                ((Button)rows.getChildren().getFirst()).fire();
                double before=panel.getHeight();
                columns.getItems().add(new CheckMenuItem("Date"));
                assertTrue(menu.isShowing());assertEquals(3,rows.getChildren().size());
                assertTrue(panel.getHeight()>before);
                columns.getItems().getLast().setText("Modified");
                assertEquals("Modified",((Button)rows.getChildren().getLast()).getText());
                menu.hide();assertNull(root.lookup("#morph-dropdown-surface"));
            } finally {MorphSurface.closeAll(stage.getScene());stage.close();motion.close();}
            return null;
        });
    }

    private static Object field(Object owner,String name) throws Exception {
        var f=owner.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(owner);
    }
    private static Button button(Node root,String text){
        return root.lookupAll(".button").stream().filter(n->n instanceof Button b&&text.equals(b.getText()))
            .map(Button.class::cast).findFirst().orElseThrow();
    }
    private static void waitForRecent(OrbitaFiles picker)throws Exception{
        long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
        while(!fx(()->(Boolean)field(picker,"ready"))&&System.nanoTime()<until)Thread.sleep(10);
        assertTrue(fx(()->(Boolean)field(picker,"ready")));
    }
    @Test void recentMetadataPreservesHistoryAndSkipsMissingFiles()throws Exception{
        var a=java.nio.file.Files.writeString(temp.resolve("z.py"),"abc");
        var b=java.nio.file.Files.createFile(temp.resolve("a.xlsx"));
        var result=OrbitaFiles.recentMetadata(List.of(a,temp.resolve("deleted"),temp,b,a));
        assertEquals(List.of(a,b),List.copyOf(result.keySet()));
        assertEquals(3,result.get(a).size());assertTrue(result.get(a).modified()>0);
        assertEquals("Python",FileBrowserUi.type(result.get(a)));
        assertEquals("Excel",FileBrowserUi.type(result.get(b)));
    }
    @Test void cloudSortingPreservesSelectionAcrossPages()throws Exception{
        var folder=new FileProvider.Entry("folder","Documents",true,0,"","",false);
        var big=new FileProvider.Entry("big","a.pdf",false,30,"2026-03-04T12:00:00+05:00","",false);
        var small=new FileProvider.Entry("small","z.py",false,10,"2026-03-04T09:00:00Z","",false);
        var middle=new FileProvider.Entry("middle","m.docx",false,20,"unknown","",false);
        FileProvider provider=(FileProvider)java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(),
            new Class<?>[]{FileProvider.class},(proxy,method,args)->switch(method.getName()){
                case "label"->"Test";case "rootId"->"root";
                case "list"->"page2".equals(args[1])?new FileProvider.Page(List.of(middle),""):
                    new FileProvider.Page(List.of(big,small,folder),"page2");
                default->throw new AssertionError(method);
            });
        CloudExplorer cloud=fx(()->{
            var view=new CloudExplorer(provider,null,()->true,e->{throw new AssertionError(e);});
            display(view);return view;
        });
        try{
            waitForListing(cloud);
            fx(()->{
                ListView<?> rows=(ListView<?>)field(cloud,"entries");
                rows.getSelectionModel().select(1);assertEquals(big,rows.getSelectionModel().getSelectedItem());
                ((Button)cloud.lookup("#cloud-column-2")).fire();
                assertEquals(List.of(folder,small,big),rows.getItems());
                ((Button)field(cloud,"more")).fire();return null;
            });
            waitForListing(cloud);
            fx(()->{
                ListView<?> rows=(ListView<?>)field(cloud,"entries");
                assertEquals(List.of(folder,small,middle,big),rows.getItems());
                assertEquals(big,rows.getSelectionModel().getSelectedItem());
                ((Button)cloud.lookup("#cloud-column-3")).fire();
                ((Button)cloud.lookup("#cloud-column-3")).fire();
                assertEquals(List.of(folder,small,big,middle),rows.getItems());
                assertEquals(big,rows.getSelectionModel().getSelectedItem());return null;
            });
        }finally{fx(()->{cloud.close();cloud.getScene().getWindow().hide();return null;});}
    }
    @Test void chooserHistorySelectionAndKeyboard() throws Exception {
        Path one=java.nio.file.Files.createFile(temp.resolve("a.txt"));
        Path two=java.nio.file.Files.createFile(temp.resolve("b.txt"));
        OrbitaFiles picker=fx(()->{
            OrbitaFiles p=new OrbitaFiles();
            var recent=OrbitaFiles.class.getDeclaredField("recent");recent.setAccessible(true);recent.set(p,List.of(one,two));
            var build=OrbitaFiles.class.getDeclaredMethod("build",Path.class,Path.class);
            build.setAccessible(true);build.invoke(p,temp,temp);
            ((Dialog<?>)field(p,"dialog")).show();return p;
        });
        try {
            fx(()->{
                DialogPane pane=((Dialog<?>)field(picker,"dialog")).getDialogPane();
                pane.applyCss();pane.layout();
                button(pane,"Недавние").fire();return null;
            });
            waitForRecent(picker);
            fx(()->{
                DialogPane pane=((Dialog<?>)field(picker,"dialog")).getDialogPane();
                var list=(ListView<?>)field(picker,"list");
                var address=(TextField)field(picker,"address");
                assertEquals("Недавние",address.getText());assertTrue(((Button)field(picker,"up")).isDisabled());
                assertEquals(2,list.getItems().size());list.getSelectionModel().select(0);
                Object selected=list.getSelectionModel().getSelectedItem();
                ((Button)pane.lookup("#picker-column-0")).fire();
                assertEquals(selected,list.getSelectionModel().getSelectedItem());assertEquals(1,list.getSelectionModel().getSelectedIndex());
                ToggleButton grid=(ToggleButton)pane.lookup("#mode-grid");
                grid.fire();pane.applyCss();pane.layout();
                Node cell=pane.lookup(".item-tile");assertNotNull(cell);
                cell.fireEvent(new javafx.scene.input.KeyEvent(javafx.scene.input.KeyEvent.KEY_PRESSED,"","",javafx.scene.input.KeyCode.A,false,true,false,false));
                assertEquals(2,list.getSelectionModel().getSelectedItems().size());
                ((Button)field(picker,"previous")).fire();assertEquals(temp.toString(),address.getText());
                ((Button)field(picker,"next")).fire();assertEquals("Недавние",address.getText());return null;
            });
            waitForRecent(picker);
            fx(()->{
                assertEquals(2,((ListView<?>)field(picker,"list")).getItems().size());return null;
            });
        } finally {fx(()->{((Dialog<?>)field(picker,"dialog")).close();return null;});}
    }
    private static void waitForListing(CloudExplorer cloud) throws Exception {
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
        while(fx(cloud::inProgress)&&System.nanoTime()<deadline)Thread.sleep(10);
        assertFalse(fx(cloud::inProgress));
    }
    @Test void cloudNavigationClearsOnlyThePreviousFolderFilter() throws Exception {
        FileProvider provider=(FileProvider)java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(),
            new Class<?>[]{FileProvider.class},(proxy,method,args)->switch(method.getName()){
                case "label"->"Test drive";
                case "rootId"->"root";
                case "list"->new FileProvider.Page("root".equals(args[0])?
                    List.of(new FileProvider.Entry("folder","Documents",true,0,"","",false)):
                    List.of(new FileProvider.Entry("file","notes.txt",false,10,"","",false)),"");
                default->throw new AssertionError(method);
            });
        MotionEngine motion=new MotionEngine();motion.configure(false,1);
        CloudExplorer cloud=fx(()->{
            var view=new CloudExplorer(provider,null,()->true,e->{throw new AssertionError(e);});
            view.animations(motion);display(view);return view;
        });
        try {
            waitForListing(cloud);
            fx(()->{
                TextField search=(TextField)field(cloud,"search");search.setText("Doc");
                ListView<?> entries=(ListView<?>)field(cloud,"entries");entries.getSelectionModel().select(0);
                entries.fireEvent(new javafx.scene.input.KeyEvent(javafx.scene.input.KeyEvent.KEY_PRESSED,"","",javafx.scene.input.KeyCode.ENTER,false,false,false,false));
                assertEquals("",search.getText());return null;
            });
            waitForListing(cloud);
            fx(()->{
                ListView<?> entries=(ListView<?>)field(cloud,"entries");
                assertEquals("notes.txt",((FileProvider.Entry)entries.getItems().getFirst()).name());
                ((TextField)field(cloud,"search")).setText("notes");
                ((Button)field(cloud,"refresh")).fire();return null;
            });
            waitForListing(cloud);
            fx(()->{
                assertEquals("notes",((TextField)field(cloud,"search")).getText());
                ((Button)field(cloud,"up")).fire();return null;
            });
            waitForListing(cloud);
            fx(()->{
                assertEquals("",((TextField)field(cloud,"search")).getText());
                ((Button)field(cloud,"previous")).fire();return null;
            });
            waitForListing(cloud);
            fx(()->{
                assertEquals("Documents",((Button)cloud.lookup("#cloud-path-1")).getText());
                ((Button)field(cloud,"following")).fire();return null;
            });
            waitForListing(cloud);
            fx(()->{assertNull(cloud.lookup("#cloud-path-1"));return null;});
        } finally {fx(()->{cloud.close();cloud.getScene().getWindow().hide();motion.close();return null;});}
    }
    private static void press(Node n,KeyCode code,boolean shift,boolean shortcut){
        n.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED,"","",code,shift,shortcut,false,false));
    }
    @Test void splitChecklistAndRemoveWholePrefix() throws Exception {
        fx(()->{
            NoteEditor editor=new NoteEditor("☑ firstsecond","",()->{});
            Stage stage=display(new VBox(editor));
            try {
                editor.select(TextPos.ofLeading(0,7),editor.getDocumentEnd());
                editor.toggle(StyleAttributeMap.BOLD);editor.toggle(StyleAttributeMap.ITALIC);
                editor.select(TextPos.ofLeading(0,7));
                press(editor,KeyCode.ENTER,false,false);
                assertEquals("☑ first\n☐ second",editor.getText());
                assertEquals(2,editor.getCaretPosition().offset());
                press(editor,KeyCode.BACK_SPACE,false,false);
                assertEquals("☑ first\nsecond",editor.getText());
                editor.undo();assertEquals("☑ first\n☐ second",editor.getText());
                editor.select(TextPos.ofLeading(1,2),editor.getDocumentEnd());
                assertEquals(NoteEditor.FormatState.ON,editor.formatState(StyleAttributeMap.BOLD));
                editor.toggle(StyleAttributeMap.BOLD);
                assertEquals(NoteEditor.FormatState.OFF,editor.formatState(StyleAttributeMap.BOLD));
                assertEquals(NoteEditor.FormatState.ON,editor.formatState(StyleAttributeMap.ITALIC));
                var copy=new NoteEditor(editor.getText(),editor.rich(),()->{});
                assertEquals(editor.getText(),copy.getText());
            } finally {stage.close();}
            return null;
        });
    }
    @Test void createNoteWhileFiltering() throws Exception {
        fx(()->{
            MotionEngine motion=new MotionEngine();motion.configure(false,1);AcademicView view=academic(motion);
            view.attach(temp,List.of(),true);Stage stage=display((Region)view.notes());
            try {
                TextField search=(TextField)view.notes().lookup("#notes-search");
                search.setText("non-matching filter");((Button)view.notes().lookup("#note-create")).fire();
                assertEquals("",search.getText());
                assertEquals(1,((ListView<?>)view.notes().lookup("#notes-list")).getItems().size());
                TextField title=(TextField)view.notes().lookup("#note-title");
                assertNotNull(title);assertEquals("Новая заметка",title.getSelectedText());
                assertNotNull(view.notes().lookup("#note-text"));
            } finally {view.close();motion.close();stage.close();}
            return null;
        });
    }
    @Test void replaceKeepsNextResultAndEscapeClosesFromReplacement() throws Exception {
        MotionEngine motion=new MotionEngine();motion.configure(false,1);
        AcademicView view=fx(()->academic(motion));
        Stage stage=fx(()->{
            var editor=new NoteEditor("cat cat cat","",()->{});
            var factory=AcademicView.class.getDeclaredMethod("noteSearchPanel",NoteEditor.class);factory.setAccessible(true);
            var panel=(Node)factory.invoke(view,editor);
            return display(new VBox(panel,editor));
        });
        try {
            fx(()->{
                Scene scene=stage.getScene();NoteEditor editor=(NoteEditor)scene.lookup("#note-text");
                press(editor,KeyCode.H,false,true);
                TextField query=(TextField)scene.lookup("#note-find-query");query.setText("cat");
                press(query,KeyCode.ENTER,true,false);
                assertEquals("3 / 3",((Label)scene.lookup("#note-find-count")).getText());
                press(query,KeyCode.F3,true,false);
                ((TextField)scene.lookup("#note-replace-value")).setText("dog");
                ((Button)scene.lookup("#note-replace-one")).fire();
                assertEquals("cat dog cat",editor.getText());return null;
            });
            fx(()->{
                Scene scene=stage.getScene();
                assertEquals("2 / 2",((Label)scene.lookup("#note-find-count")).getText());
                ((Button)scene.lookup("#note-replace-one")).fire();
                assertEquals("cat dog dog",((NoteEditor)scene.lookup("#note-text")).getText());
                NoteEditor editor=(NoteEditor)scene.lookup("#note-text");
                editor.appendText(" cat");
                Button replace=(Button)scene.lookup("#note-replace-one");
                replace.fire();
                assertEquals("cat dog dog cat",editor.getText(),"stale match must not be overwritten");
                assertTrue(editor.selectedMatch(editor.matches("cat").getFirst()));
                ((TextField)scene.lookup("#note-find-query")).setText("absent");
                assertTrue(replace.isDisabled());assertTrue(scene.lookup("#note-find-next").isDisabled());
                press(scene.lookup("#note-replace-value"),KeyCode.ESCAPE,false,false);
                assertFalse(scene.lookup("#note-find-panel").isManaged());return null;
            });
        } finally {fx(()->{view.close();motion.close();stage.close();return null;});}
    }

    @Test void submissionRequirementsFollowEditsAndRestoredDrafts()throws Exception{
        fx(()->{
            var send=new Button();var hint=new Label();var files=new ListView<Path>();
            var answer=new TextArea();var hours=new TextField();var minutes=new TextField();
            var rating=new javafx.beans.property.SimpleIntegerProperty();
            FxWorkspace.bindSubmissionRequirements(send,hint,files,answer,hours,minutes,rating);
            assertTrue(send.isDisabled());assertTrue(hint.isManaged());
            assertEquals("",hours.getText());assertEquals("",minutes.getText());
            hours.setText("00");minutes.setText("30");rating.set(5);answer.setText("  ");
            assertTrue(send.isDisabled());assertTrue(hint.getText().contains("Текстовый ответ"));
            files.getItems().add(temp.resolve("answer.pdf"));assertFalse(send.isDisabled());
            files.getItems().clear();assertTrue(send.isDisabled());
            answer.setText("Ответ");assertFalse(send.isDisabled());assertFalse(hint.isManaged());
            minutes.setText("60");assertTrue(send.isDisabled());
            minutes.setText("00");assertTrue(send.isDisabled());
            hours.setText("02");assertFalse(send.isDisabled());
            rating.set(0);assertTrue(send.isDisabled());rating.set(6);assertTrue(send.isDisabled());
            rating.set(1);assertFalse(send.isDisabled());
            var restored=new Button();
            FxWorkspace.bindSubmissionRequirements(restored,new Label(),files,answer,hours,minutes,rating);
            assertFalse(restored.isDisabled());return null;
        });
    }
}
