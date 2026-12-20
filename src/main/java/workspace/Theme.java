package workspace;

import java.util.List;
import java.util.regex.Pattern;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Path;

/** Restricted data-only themes: no executable CSS from imported files. */
public record Theme(int version, String name, String background, String sidebar, String surface,
                    String text, String muted, String accent, int radius, int fontSize) {
    private static final Pattern HEX = Pattern.compile("#[0-9a-fA-F]{6}");
    private static final ObjectMapper JSON = new ObjectMapper();
    public Theme {
        if(version != 1 || name == null || name.isBlank() || name.length()>80 || radius<0 || radius>16 || fontSize<12 || fontSize>20) throw new IllegalArgumentException("Некорректные параметры темы");
        for(String c : List.of(background, sidebar, surface, text, muted, accent)) if(!HEX.matcher(c).matches()) throw new IllegalArgumentException("Некорректный цвет");
        if(contrast(text,background)<4.5||contrast(text,sidebar)<4.5||contrast(text,surface)<4.5||contrast(muted,background)<4.5||contrast(muted,sidebar)<4.5||contrast(accent,background)<4.5)
            throw new IllegalArgumentException("Недостаточный контраст текста или акцента (минимум 4,5:1)");
    }
    static double contrast(String a,String b){double x=luminance(a),y=luminance(b);return (Math.max(x,y)+.05)/(Math.min(x,y)+.05);}
    private static double luminance(String c){double[] v=new double[3];for(int i=0;i<3;i++){double x=Integer.parseInt(c.substring(i*2+1,i*2+3),16)/255.0;v[i]=x<=.04045?x/12.92:Math.pow((x+.055)/1.055,2.4);}return .2126*v[0]+.7152*v[1]+.0722*v[2];}
    public static final Theme GRAPHITE=new Theme(1,"Графит","#191919","#121212","#292929","#eeeeee","#aaaaaa","#dedede",6,14);
    public static final Theme LIGHT=new Theme(1,"Светлая","#ffffff","#f1f1f1","#e7e7e7","#202020","#626262","#343434",6,14);
    public String css(){return "-jw-radius:"+radius+"px;-jw-bg:"+background+";-jw-side:"+sidebar+";-jw-opaque:"+surface+";-jw-surface:"+surface+";-jw-text:"+text+";-jw-muted:"+muted+";-jw-accent:"+accent+";-jw-hover:"+stateColor(.10)+";-jw-pressed:"+stateColor(.18)+";-fx-font-size:"+fontSize+"px;";}
    private String stateColor(double strength){
        // Move surface toward foreground only while keeping readable labels.
        for(double f=strength;f>=0;f-=.02){int a=Integer.parseInt(surface.substring(1),16),b=Integer.parseInt(text.substring(1),16);int out=0;
            for(int shift:new int[]{16,8,0})out|=((int)Math.round(((a>>shift)&255)*(1-f)+((b>>shift)&255)*f))<<shift;
            String color=String.format(java.util.Locale.ROOT,"#%06x",out);
            if(contrast(text,color)>=4.5&&contrast(muted,color)>=4.5)return color;
        }return surface;
    }
    public String radiusStylesheet(){
        String css=".settings-navigation,.sound-event-row,.button:hover,.button:focused,.button:pressed,.toggle-button:hover,.toggle-button:focused,.toggle-button:selected,.text-field:focused,.combo-box:focused,.button,.toggle-button,.combo-box,.combo-box-base,.color-picker,.text-field,.text-area,.menu-button,.context-menu,.jw-context,.menu-item,.file-tile,.status,.selection-bar,.address-active,.breadcrumb-bar,.tab,.calendar-day,.academic-event,.check-box > .box,.scroll-bar > .thumb,.slider .track,.slider .thumb,.download-progress > .track,.download-progress > .bar,.progress-bar > .track,.progress-bar > .bar,.dialog-pane,.tooltip,.list-cell,.table-row-cell,.date-picker,.date-picker > .arrow-button,.date-picker-popup,.date-picker-popup .day-cell,.combo-box-popup > .list-view,.color-picker > .arrow-button,.titled-pane > .title,.titled-pane > .content,.file-list-header,.breadcrumb-segment:hover,.submission-response.text-area,.file-surface,.file-view-modes,.view-mode-indicator,.submission-drop,.segmented-audio,.file-list .list-cell,.file-list .list-cell:filled{-fx-background-radius:"+radius+"px;-fx-border-radius:"+radius+"px;}.editor-root .tab-header-area .tab-header-background{-fx-background-radius:0;-fx-border-radius:0;}.text-area .content{-fx-background-radius:0;-fx-border-radius:0;}.context-menu .menu-item{-fx-background-radius:"+Math.max(0,radius-4)+"px;}";
        return "data:text/css;base64,"+java.util.Base64.getEncoder().encodeToString(css.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
    public String json() throws IOException { return JSON.writeValueAsString(this); }
    public static Theme parse(String json) throws IOException { return JSON.readValue(json,Theme.class); }
    public static Theme read(Path p) throws IOException { if(java.nio.file.Files.size(p)>16384)throw new IOException("Файл темы слишком большой");return parse(java.nio.file.Files.readString(p)); }
    public void write(Path p) throws IOException { JSON.writerWithDefaultPrettyPrinter().writeValue(p.toFile(),this); }
}
