package workspace;

import java.io.*;
import java.nio.file.*;
import java.util.List;

/** Only use helpers shipped beside this installation's application JAR. */
enum PreviewBackend {
    PDF("orbita-pdf", "workspace.PdfBoxWorker", 384),
    EXCEL("orbita-excel", "workspace.PoiSpreadsheetWorker", 512);

    private final String name, main;
    private final int heap;
    private volatile boolean disabled;
    private boolean nativeProcess;

    PreviewBackend(String name, String main, int heap) {
        this.name = name;
        this.main = main;
        this.heap = heap;
    }

    private Path executable() {
        if (disabled || Boolean.getBoolean("orbita.preview.jvm")) return null;
        try {
            var location = PreviewBackend.class.getProtectionDomain().getCodeSource().getLocation();
            Path jar = Path.of(location.toURI());
            if (!Files.isRegularFile(jar)) return null;
            Path dir = jar.getParent().resolve("native").resolve(name);
            Path exe = dir.resolve(name + (File.separatorChar == '\\' ? ".exe" : ""));
            return Files.isRegularFile(exe, LinkOption.NOFOLLOW_LINKS) && Files.isExecutable(exe)
                && exe.toRealPath().startsWith(jar.toRealPath().getParent()) ? exe : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    // Called under the corresponding worker lock. Each backend fails over independently.
    Process start() throws IOException {
        nativeProcess = false;
        Path exe = executable();
        if (exe != null) {
            try {
                Process child = launch(List.of(exe.toString(), "-Djava.awt.headless=true", "-Xmx" + heap + "m", "--server"));
                nativeProcess = true;
                return child;
            } catch (IOException unavailable) {
                disabled = true;
            }
        }
        String java = Path.of(System.getProperty("java.home"), "bin",
                File.separatorChar == '\\' ? "java.exe" : "java").toString();
        return launch(List.of(java, "-Xms16m", "-Xmx" + heap + "m", "-XX:+UseSerialGC",
                "-XX:TieredStopAtLevel=1", "-Djava.awt.headless=true", "-cp",
                System.getProperty("java.class.path"), main, "--server"));
    }

    private static Process launch(List<String> command) throws IOException {
        return new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start();
    }

    boolean retryOnJvm(IOException failure) {
        if (!nativeProcess || failure instanceof InterruptedIOException ||
                Thread.currentThread().isInterrupted() || "PW_PDF_PASSWORD_REQUIRED".equals(failure.getMessage()))
            return false;
        nativeProcess = false;
        disabled = true;
        System.err.println("Orbita: " + name + " unavailable, using JVM");
        return true;
    }
}
