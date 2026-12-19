package workspace;

import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** One homework/reconnect operation per profile, including detached windows. */
final class AcademyPoll {
    static final int INTERVAL_MINUTES=5;
    private static final Set<Path> ACTIVE=ConcurrentHashMap.newKeySet();
    private AcademyPoll(){}
    static boolean tryStart(Path root){return ACTIVE.add(root.toAbsolutePath().normalize());}
    static boolean running(Path root){return ACTIVE.contains(root.toAbsolutePath().normalize());}
    static void finish(Path root){ACTIVE.remove(root.toAbsolutePath().normalize());}
}
