package workspace;

import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import java.util.function.Supplier;

/** Shared file surfaces. Navigation permissions and actions stay with each provider. */
final class FileBrowserUi {
    record Context(Supplier<Theme> theme,MotionEngine motion,java.util.function.BooleanSupplier colored) {}
    static void list(ListView<?> list){
        if(!list.getStyleClass().contains("file-list"))list.getStyleClass().add("file-list");
    }
    static void column(Region node,int index,ListView<?> list,javafx.scene.Parent host,
                       Supplier<Theme> theme,javafx.beans.property.BooleanProperty... enabled){
        var inputs=new java.util.ArrayList<javafx.beans.Observable>();
        inputs.add(list.widthProperty());inputs.add(host.styleProperty());inputs.add(host.getStyleClass());
        java.util.Collections.addAll(inputs,enabled);
        var width=javafx.beans.binding.Bindings.createDoubleBinding(()->{
            double font=theme.get().fontSize(),unit=UiDensity.from(host).controlHeight(font);
            double available=Math.max(0,list.getWidth()-Math.ceil(unit*1.35));
            double em=available/font;
            double[] fractions=em<22?new double[]{1,0,0,0}:em<33?new double[]{.66,0,.34,0}:
                em<45?new double[]{.49,0,.21,.30}:new double[]{.43,.19,.16,.22};
            double total=0;
            for(int i=0;i<4;i++){
                if(enabled.length>0&&!enabled[i].get())fractions[i]=0;
                total+=fractions[i];
            }
            return total==0?0:available*fractions[index]/total;
        },inputs.toArray(javafx.beans.Observable[]::new));
        node.minWidthProperty().bind(width);node.prefWidthProperty().bind(width);node.maxWidthProperty().bind(width);
        node.visibleProperty().bind(width.greaterThan(0));node.managedProperty().bind(node.visibleProperty());
    }
    static HBox header(){
        HBox bar=new HBox();bar.setAlignment(Pos.CENTER_LEFT);bar.getStyleClass().add("file-list-header");
        return bar;
    }
    static void sortTitle(Button b,String label,boolean active,boolean descending){
        b.setText(UiLanguage.text(label));b.setContentDisplay(ContentDisplay.RIGHT);
        b.setGraphic(active?Icons.icon(descending?"arrow-down":"arrow-up",14):null);
        b.setAccessibleText(b.getText()+(active?(descending?", по убыванию":", по возрастанию"):""));
    }
    static HBox segment(Button name,MenuButton arrow,Supplier<Theme> theme,MotionEngine motion){
        name.getStyleClass().add("breadcrumb");
        arrow.getStyleClass().add("breadcrumb-arrow");
        arrow.setAccessibleText("Вложенные папки "+name.getText());
        MorphMenuSkin.install(arrow,theme,motion);
        HBox box=new HBox(0,name,arrow);box.setAlignment(Pos.CENTER_LEFT);
        box.getStyleClass().add("breadcrumb-segment");return box;
    }
    static Node glyph(String name,boolean folder,int size,Context ctx){
        return FileGlyphs.icon(name,folder,size,ctx.theme().get(),ctx.colored().getAsBoolean());
    }
    interface Item {
        String name();
        boolean folder();
        long size();
        long modified();
        default String sortExtension(){
            String name=name();int dot=name.lastIndexOf('.');
            return dot>0?name.substring(dot).toLowerCase(java.util.Locale.ROOT):"";
        }
    }
    static final java.util.List<String> COLUMNS=java.util.List.of("Имя","Тип","Размер","Дата изменения");
    static <T extends Item> java.util.Comparator<T> order(String column,boolean descending){
        java.util.Comparator<T> by=switch(java.util.Objects.toString(column,"Имя")){
            case "Размер"->java.util.Comparator.comparingLong(Item::size);
            case "Дата изменения"->java.util.Comparator.comparingLong(Item::modified);
            case "Тип"->java.util.Comparator.comparing(Item::sortExtension);
            default->java.util.Comparator.comparing(Item::name,String.CASE_INSENSITIVE_ORDER);
        };
        return java.util.Comparator.<T,Boolean>comparing(Item::folder).reversed()
            .thenComparing(descending?by.reversed():by)
            .thenComparing(Item::name,String.CASE_INSENSITIVE_ORDER).thenComparing(Item::name);
    }
    private static final java.time.format.DateTimeFormatter DATE=java.time.format.DateTimeFormatter
        .ofPattern("d MMM yyyy",java.util.Locale.forLanguageTag("ru")).withZone(java.time.ZoneId.systemDefault());
    static String type(Item item){
        if(item.folder())return UiLanguage.text("Папка");
        String ext=item.sortExtension().replace(".","").toUpperCase(java.util.Locale.ROOT);
        return switch(ext){
            case "PY"->"Python";case "JS","MJS"->"JavaScript";case "DOC","DOCX"->"Word";
            case "XLS","XLSX"->"Excel";case "PPT","PPTX"->"PowerPoint";
            default->ext.isEmpty()?UiLanguage.text("Файл"):ext;
        };
    }
    static HBox details(Node icon,Item item,java.util.function.BiConsumer<Region,Integer> fit){
        Label label=new Label(item.name());label.setMinWidth(0);label.setMaxWidth(Double.MAX_VALUE);
        label.setTextOverrun(OverrunStyle.ELLIPSIS);HBox.setHgrow(label,Priority.ALWAYS);
        HBox first=new HBox(8,icon,label);first.setAlignment(Pos.CENTER_LEFT);fit.accept(first,0);
        HBox result=new HBox(first);result.setAlignment(Pos.CENTER_LEFT);result.getStyleClass().add("file-list-row");
        String size=item.folder()||item.size()<0?"—":FxWorkspace.formatSize(item.size());
        String date=item.modified()>0?DATE.format(java.time.Instant.ofEpochMilli(item.modified())):"—";
        for(String value:java.util.List.of(type(item),size,date)){
            Label cell=new Label(value);cell.getStyleClass().add("muted");cell.setTextOverrun(OverrunStyle.ELLIPSIS);
            fit.accept(cell,result.getChildren().size());result.getChildren().add(cell);
        }
        return result;
    }
}
