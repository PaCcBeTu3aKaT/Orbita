package workspace;

import com.fasterxml.jackson.databind.ObjectMapper;
import ru.javajournal.core.model.Homework;
import java.io.IOException;
import java.nio.file.*;
import java.time.*;
import java.util.*;

/** Profile-local academic data. Official deadlines and personal plans have separate identities. */
final class AcademicStore {
    enum Kind { OFFICIAL, PLAN, TASK, DEADLINE, REMINDER, PROJECT, EVENT }
    record Event(String id, Kind kind, String title, String date, String taskId, String subject,
                 String icon, String color, String description, boolean done, String status, String file, String noteId, String time, Details details) {
        Event {time=Objects.toString(time,"");details=details==null?Details.EMPTY:details;}
        Event(String id,Kind kind,String title,String date,String taskId,String subject,String icon,String color,String description,boolean done,String status,String file,String noteId,String time){this(id,kind,title,date,taskId,subject,icon,color,description,done,status,file,noteId,time,Details.EMPTY);}
        Event(String id,Kind kind,String title,String date,String taskId,String subject,String icon,String color,String description,boolean done,String status,String file,String noteId){this(id,kind,title,date,taskId,subject,icon,color,description,done,status,file,noteId,"");}
        LocalDate day(){return LocalDate.parse(date);}
        Event at(LocalDate d){Details moved=details; if(!details.endDate().isBlank())moved=new Details(details.priority(),details.steps(),details.progress(),LocalDate.parse(details.endDate()).plusDays(java.time.temporal.ChronoUnit.DAYS.between(day(),d)).toString(),details.endTime());return new Event(id,kind,title,d.toString(),taskId,subject,icon,color,description,done,status,file,noteId,time,moved);}
        boolean occursOn(LocalDate d){return !d.isBefore(day())&&(details.endDate().isBlank()?d.equals(day()):!d.isAfter(LocalDate.parse(details.endDate())));}
        Event completed(boolean value){return new Event(id,kind,title,date,taskId,subject,icon,color,description,value,status,file,noteId,time,details);}
        boolean official(){return kind==Kind.OFFICIAL;}
    }
    record Details(String priority,String steps,int progress,String endDate,String endTime){
        static final Details EMPTY=new Details("","",0,"","");
        Details{priority=Objects.toString(priority,"");steps=Objects.toString(steps,"");endDate=Objects.toString(endDate,"");endTime=Objects.toString(endTime,"");if(progress<0||progress>100)throw new IllegalArgumentException("Прогресс должен быть от 0 до 100");}
    }
    record Note(String id,String title,String body,String subject,String taskId,String icon,boolean pinned,String updated,String folder,List<NoteAssets.Asset> attachments,String linkedFile,String eventId,String repository,String rich) {
        Note {folder=NoteFolders.validate(folder);attachments=attachments==null?List.of():List.copyOf(attachments);linkedFile=Objects.toString(linkedFile,"");eventId=Objects.toString(eventId,"");repository=Objects.toString(repository,"");rich=Objects.toString(rich,"");}
        Note(String id,String title,String body,String subject,String taskId,String icon,boolean pinned,String updated){this(id,title,body,subject,taskId,icon,pinned,updated,"",List.of(),"","","","");}
        Note edit(String title,String body,String subject,String task,String icon,boolean pinned){return new Note(id,title,body,subject,task,icon,pinned,Instant.now().toString(),folder,attachments,linkedFile,eventId,repository,rich);}
        Note formatted(String title,String body,String subject,String task,String icon,boolean pinned,String rich){return new Note(id,title,body,subject,task,icon,pinned,Instant.now().toString(),folder,attachments,linkedFile,eventId,repository,rich);}
        Note details(String folder,List<NoteAssets.Asset> files,String link,String event,String repo){return new Note(id,title,body,subject,taskId,icon,pinned,Instant.now().toString(),folder,files,link,event,repo,rich);}
        Note copy(String newId,String title){return new Note(newId,title,body,subject,taskId,icon,false,Instant.now().toString(),folder,attachments,linkedFile,eventId,repository,rich);}
    }
    record State(List<Event> events,List<Note> notes,List<String> delivered){State{events=List.copyOf(events);notes=List.copyOf(notes);delivered=delivered==null?List.of():List.copyOf(delivered);}}
    private static final ObjectMapper JSON=new ObjectMapper();
    private static final Map<Path,AcademicStore> OPEN=new HashMap<>();
    static synchronized AcademicStore open(Path root)throws IOException{
        Path key=root.toRealPath();AcademicStore found=OPEN.get(key);if(found!=null)return found;
        AcademicStore result=new AcademicStore(key);OPEN.put(key,result);return result;
    }
    static synchronized void forget(Path root){OPEN.remove(root.toAbsolutePath().normalize());}
    private final Path file; private volatile State state;
    AcademicStore(Path root)throws IOException{
        Path dir=root.resolve(".journal");Files.createDirectories(dir);if(Files.isSymbolicLink(dir))throw new IOException("Недопустимый служебный каталог");
        file=dir.resolve("academic.json");if(Files.isSymbolicLink(file))throw new IOException("Недопустимый файл данных");
        state=Files.exists(file)?JSON.readValue(file.toFile(),State.class):new State(List.of(),List.of(),List.of());
        if(state.events()==null||state.notes()==null)throw new IOException("Некорректные данные планировщика");
    }
    List<Event> events(){return state.events();}
    List<Note> notes(){return state.notes();}
    synchronized void sync(List<Homework> tasks)throws IOException{
        Map<String,Event> next=new LinkedHashMap<>();for(Event e:state.events())next.put(e.id(),e);
        for(Homework h:tasks){if(h.due()==null||h.id()==null||h.status()==ru.javajournal.core.model.HomeworkStatus.deleted)continue;String id="official:"+h.id();Event old=next.get(id);
            next.put(id,new Event(id,Kind.OFFICIAL,h.title(),h.due().toString(),h.id(),h.subject(),old==null?"flag":old.icon(),old==null?"":old.color(),h.description(),h.status()==ru.javajournal.core.model.HomeworkStatus.done||h.status()==ru.javajournal.core.model.HomeworkStatus.review,officialStatus(h),old==null?"":old.file(),old==null?"":old.noteId()));}
        Set<String> seen=new HashSet<>();for(Homework h:tasks)if(h.due()!=null&&h.status()!=ru.javajournal.core.model.HomeworkStatus.deleted)seen.add("official:"+h.id());
        next.entrySet().removeIf(x->x.getValue().official()&&!seen.contains(x.getKey()));
        save(new State(List.copyOf(next.values()),state.notes(),state.delivered()));
    }
    synchronized void put(Event e)throws IOException{
        if(e.official()||state.events().stream().anyMatch(x->x.id().equals(e.id())&&x.official()))throw new IllegalArgumentException("Официальный дедлайн защищён");
        if(e.title().isBlank())throw new IllegalArgumentException("Введите название");e.day();if(!e.time().isBlank())LocalTime.parse(e.time());if(!e.details().endDate().isBlank()){LocalDate end=LocalDate.parse(e.details().endDate());if(end.isBefore(e.day()))throw new IllegalArgumentException("Окончание раньше начала");if(!e.details().endTime().isBlank()&&end.equals(e.day())&&!e.time().isBlank()&&LocalTime.parse(e.details().endTime()).isBefore(LocalTime.parse(e.time())))throw new IllegalArgumentException("Время окончания раньше начала");}
        var old=state.events().stream().filter(x->x.id().equals(e.id())).findFirst().orElse(null);
        var list=new ArrayList<>(state.events());list.removeIf(x->x.id().equals(e.id()));list.add(e);
        List<String> delivered=state.delivered();
        if(e.kind()==Kind.REMINDER&&(old==null||!old.date().equals(e.date())||!old.time().equals(e.time())||old.done()&&!e.done()))
            delivered=delivered.stream().filter(k->!k.startsWith(e.id()+"|")).toList();
        save(new State(List.copyOf(list),state.notes(),delivered));
    }
    synchronized Event plan(Event source,LocalDate d)throws IOException{
        if(!source.official())throw new IllegalArgumentException("Не официальный дедлайн");
        String id="plan:"+source.taskId();Event prev=state.events().stream().filter(e->e.id().equals(id)).findFirst().orElse(null);
        Event e=prev==null?new Event(id,Kind.PLAN,source.title(),d.toString(),source.taskId(),source.subject(),"calendar","",source.description(),false,"","",""):prev.at(d);
        put(e);return e;
    }
    synchronized void delete(String id)throws IOException{if(state.events().stream().anyMatch(e->e.id().equals(id)&&e.official()))throw new IllegalArgumentException("Официальный дедлайн нельзя удалить");save(new State(state.events().stream().filter(e->!e.id().equals(id)).toList(),state.notes(),state.delivered()));}
    synchronized void put(Note n)throws IOException{Note old=state.notes().stream().filter(x->x.id().equals(n.id())).findFirst().orElse(null);if(old!=null&&!old.equals(n))new NoteVersions(file.getParent().getParent()).record(old,false);if(n.title().isBlank())throw new IllegalArgumentException("Введите название заметки");var list=new ArrayList<>(state.notes());list.removeIf(x->x.id().equals(n.id()));list.add(n);save(new State(state.events(),List.copyOf(list),state.delivered()));}
    synchronized void deleteNote(String id)throws IOException{Note old=state.notes().stream().filter(n->n.id().equals(id)).findFirst().orElse(null);if(old!=null)new NoteVersions(file.getParent().getParent()).record(old,true);save(new State(state.events(),state.notes().stream().filter(n->!n.id().equals(id)).toList(),state.delivered()));}
    synchronized void customizeOfficial(String id,String icon,String color,String file,String note)throws IOException{
        var list=new ArrayList<>(state.events());for(int i=0;i<list.size();i++){Event e=list.get(i);if(e.id().equals(id)&&e.official()){list.set(i,new Event(e.id(),e.kind(),e.title(),e.date(),e.taskId(),e.subject(),icon,color,e.description(),e.done(),e.status(),file,note,e.time()));save(new State(List.copyOf(list),state.notes(),state.delivered()));return;}}throw new IllegalArgumentException("Дедлайн не найден");
    }
    static String officialStatus(Homework h){return switch(h.status()){case review->"Сдано";case done->"Проверено"+(h.grade()==null?"":" · "+h.grade());case pending->"Не сдано";default->h.status().label();};}
    synchronized List<Event> dueReminders(LocalDateTime now)throws IOException{return dueReminders(now,LocalTime.of(10,0),true);}
    synchronized List<Event> dueReminders(LocalDateTime now,LocalTime automatic,boolean enabled)throws IOException{
        var delivered=new LinkedHashSet<>(state.delivered());List<Event> due=new ArrayList<>();
        for(Event e:state.events()){
            LocalDateTime at;
            if(e.kind()==Kind.REMINDER&&!e.done()){
                if(e.status().startsWith("source:")&&state.events().stream().noneMatch(x->x.id().equals(e.status().substring(7))&&!x.done()))continue;
                if(!e.status().startsWith("source:")&&!e.taskId().isBlank()&&state.events().stream().noneMatch(x->x.official()&&x.taskId().equals(e.taskId())&&!x.done()))continue;
                at=LocalDateTime.of(e.day(),e.time().isBlank()?LocalTime.of(9,0):LocalTime.parse(e.time()));
            }else if(enabled&&e.official()&&!e.done()&&!e.day().isBefore(now.toLocalDate())&&state.events().stream().noneMatch(x->x.kind()==Kind.REMINDER&&x.status().equals("source:"+e.id())&&!x.done()&&!x.day().isBefore(e.day().minusDays(1))&&!x.day().isAfter(e.day())))at=e.day().minusDays(1).atTime(automatic);
            else continue;
            if(!at.isAfter(now)){String key=e.id()+"|"+e.date()+"|"+(e.official()?"automatic":e.time());if(delivered.add(key)){
                due.add(e);
                if(e.kind()==Kind.REMINDER&&e.status().startsWith("source:"))for(Event official:state.events())
                    if(official.official()&&e.status().equals("source:"+official.id())&&!e.day().isBefore(official.day().minusDays(1))&&!e.day().isAfter(official.day()))
                        delivered.add(official.id()+"|"+official.date()+"|automatic");
            }}
        }
        if(!due.isEmpty())save(new State(state.events(),state.notes(),List.copyOf(delivered)));return due;
    }
    synchronized Event reminder(Event source,LocalDateTime at)throws IOException{
        String id=source==null?UUID.randomUUID().toString():"reminder:"+source.id();
        Event e=new Event(id,Kind.REMINDER,source==null?"Напоминание":source.title(),at.toLocalDate().toString(),source==null?"":source.taskId(),source==null?"":source.subject(),"bell","",source==null?"":source.description(),false,source==null?"":"source:"+source.id(),"","",at.toLocalTime().toString());put(e);return e;
    }
    synchronized Note editNote(String id,String title,String body,String subject,String task,String icon,boolean pinned,String rich)throws IOException{var old=state.notes().stream().filter(n->n.id().equals(id)).findFirst().orElseThrow();if(old.title().equals(title)&&old.body().equals(body)&&old.subject().equals(subject)&&old.taskId().equals(task)&&old.icon().equals(icon)&&old.pinned()==pinned&&old.rich().equals(rich))return old;var n=old.formatted(title,body,subject,task,icon,pinned,rich);put(n);return n;}
    private static Integer cachedGrade(Event e){try{if(e.status().startsWith("Проверено · "))return Integer.valueOf(e.status().substring(12));if(e.status().matches("Проверено \\([0-9]+\\)"))return Integer.valueOf(e.status().substring(11,e.status().length()-1));}catch(NumberFormatException ignored){}return null;}
    List<Homework> cachedHomework(){return state.events().stream().filter(Event::official).map(e->new Homework(e.taskId(),e.subject(),e.title(),e.description(),e.day(),"",Arrays.stream(ru.javajournal.core.model.HomeworkStatus.values()).filter(s->s.label().equals(e.status())||s==ru.javajournal.core.model.HomeworkStatus.review&&e.status().equals("Сдано")||s==ru.javajournal.core.model.HomeworkStatus.done&&e.status().startsWith("Проверено")).findFirst().orElse(ru.javajournal.core.model.HomeworkStatus.pending),cachedGrade(e),"")).toList();}
    private void save(State next)throws IOException{if(next.equals(state))return;Path tmp=Files.createTempFile(file.getParent(),"academic-",".part");try{JSON.writerWithDefaultPrettyPrinter().writeValue(tmp.toFile(),next);try{Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}catch(AtomicMoveNotSupportedException e){Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING);}State before=state;state=next;Path root=file.getParent().getParent();for(Note n:next.notes())if(!before.notes().contains(n))ChangeJournal.add(root,"Заметка изменена",n.title());for(Note n:before.notes())if(next.notes().stream().noneMatch(x->x.id().equals(n.id())))ChangeJournal.add(root,"Заметка удалена",n.title());for(Event e:next.events())if(!e.official()&&!before.events().contains(e))ChangeJournal.add(root,"Событие изменено",e.title());for(Event e:before.events())if(!e.official()&&next.events().stream().noneMatch(x->x.id().equals(e.id())))ChangeJournal.add(root,"Событие удалено",e.title());}finally{Files.deleteIfExists(tmp);}}
}
