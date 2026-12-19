package workspace;
public final class Main {
    private Main() {}
    public static void main(String[] args) {
        PerformanceMetrics.begin();
        GoogleDesktopRegistration.rememberPackaged();
        javafx.application.Application.launch(FxWorkspace.class,args);
    }
}
