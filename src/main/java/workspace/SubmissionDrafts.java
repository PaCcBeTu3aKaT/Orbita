package workspace;
import com.fasterxml.jackson.databind.ObjectMapper;
import ru.javajournal.core.api.TopAcademySource;
import ru.javajournal.core.service.WorkSubmission;import java.io.*;import java.nio.file.*;import java.util.*;
final class SubmissionDrafts {
 private static final ObjectMapper JSON=new ObjectMapper();
 record Draft(List<String> files,String answer,String hours,String minutes,int rating,List<Integer> tags,String comment,boolean uncertain){Draft{files=List.copyOf(files);tags=List.copyOf(tags);}static Draft empty(){return new Draft(List.of(),"","","",0,List.of(),"",false);}}
 private final Path folder;SubmissionDrafts(Path root)throws IOException{folder=Disk.directory(root.toFile(),root.resolve(".journal/submissions").toFile()).toPath();}
 private Path file(String id){return folder.resolve(Disk.key(id)+".json");}
 Draft load(String id)throws IOException{Path path=file(id);if(!Files.exists(path,LinkOption.NOFOLLOW_LINKS))return Draft.empty();if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)||Files.size(path)>2*1024*1024)throw new IOException("Черновик недоступен");return JSON.readValue(path.toFile(),Draft.class);}
 void save(String id,Draft draft)throws IOException{Path temp=Files.createTempFile(folder,"draft-",".part");try{JSON.writeValue(temp.toFile(),draft);if(Files.size(temp)>2*1024*1024)throw new IOException("Черновик слишком большой");try{Files.move(temp,file(id),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}catch(AtomicMoveNotSupportedException e){Files.move(temp,file(id),StandardCopyOption.REPLACE_EXISTING);}}finally{Files.deleteIfExists(temp);}}
 /** Record uncertainty before the POST; only a definite create rejection restores the old draft. */
 @FunctionalInterface interface Send { WorkSubmission.Result execute() throws IOException; }
 WorkSubmission.Result send(String id,Draft draft,Send request)throws IOException{
     save(id,new Draft(draft.files(),draft.answer(),draft.hours(),draft.minutes(),draft.rating(),draft.tags(),draft.comment(),true));
     try{return request.execute();}
     catch(TopAcademySource.AuthException | TopAcademySource.AccessDeniedException | TopAcademySource.SubmissionRejectedException rejected){
         try{save(id,draft);}
         catch(IOException failure){
             rejected.addSuppressed(failure);
             throw new IOException("Академия отклонила отправку, но не удалось обновить черновик. Проверьте статус перед повтором.",rejected);
         }
         throw rejected;
     }
 }
 void remove(String id)throws IOException{Files.deleteIfExists(file(id));}
}
