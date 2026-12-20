package workspace;

import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** One homework sync, submission or reconnect operation per profile, including detached windows. */
final class AcademyPoll {
    static final int INTERVAL_MINUTES=5;
    private static final Map<Path,String> ACTIVE=new ConcurrentHashMap<>();
    private AcademyPoll(){}
    static boolean tryStart(Path root){return ACTIVE.putIfAbsent(root.toAbsolutePath().normalize(),"")==null;}
    static boolean running(Path root){return ACTIVE.containsKey(root.toAbsolutePath().normalize());}
    static void finish(Path root){ACTIVE.remove(root.toAbsolutePath().normalize(),"");}
    static boolean beginSubmission(Path root,String id){
        if(id==null||id.isBlank())throw new IllegalArgumentException("Не задан номер работы");
        return ACTIVE.putIfAbsent(root.toAbsolutePath().normalize(),id)==null;
    }
    static boolean submitting(Path root,String id){return id.equals(ACTIVE.get(root.toAbsolutePath().normalize()));}
    static void finishSubmission(Path root,String id){ACTIVE.remove(root.toAbsolutePath().normalize(),id);}
}
