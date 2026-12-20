package ru.javajournal.core.service;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
/** Local draft and bounded temporary upload, based on the JavaJournal submission contract. */
public final class WorkSubmission {
    private WorkSubmission() {}
    public static final long LIMIT=100L*1024*1024;
    public record Form(String homeworkId,int type,List<Path> files,String answer,int hours,int minutes,int rating,List<Integer> tags,String comment) {
        public Form(String homeworkId,int type,List<Path> files,String answer,int hours,int minutes,int rating,String comment){this(homeworkId,type,files,answer,hours,minutes,rating,List.of(),comment);}
        public Form {
            files=List.copyOf(files);tags=List.copyOf(new LinkedHashSet<>(tags));if(tags.stream().anyMatch(t->t==null||t<1||t>7))throw new IllegalArgumentException("Неизвестный тег отзыва");answer=Objects.toString(answer,"");comment=Objects.toString(comment,"");
            if(homeworkId==null||!homeworkId.matches("[0-9]{1,10}"))throw new IllegalArgumentException("Некорректный ID задания");
            try{if(Integer.parseInt(homeworkId)<=0)throw new NumberFormatException();}catch(NumberFormatException e){throw new IllegalArgumentException("Некорректный ID задания");}
            if(type!=0&&type!=1)throw new IllegalArgumentException("Неизвестный тип задания");
            if(hours<0||hours>999||minutes<0||minutes>59||hours+minutes==0)throw new IllegalArgumentException("Укажите время выполнения");
            if(rating<1||rating>5)throw new IllegalArgumentException("Оценка задания от 1 до 5");
            if(files.size()>100||answer.length()>100000||comment.length()>10000)throw new IllegalArgumentException("Слишком большой черновик");
            if(files.isEmpty()&&answer.isBlank())throw new IllegalArgumentException("Добавьте файл или ответ");
        }
    }
    /** The two fields are intentionally empty for a new draft; no duration is guessed. */
    public record Duration(int hours,int minutes) {}
    public static Duration parseDuration(String hours,String minutes) {
        if(hours==null||minutes==null||!hours.matches("[0-9]{1,2}")||!minutes.matches("[0-9]{1,2}"))
            throw new IllegalArgumentException("Укажите часы и минуты выполнения (введите 0, если часов или минут не было)");
        int h=Integer.parseInt(hours),m=Integer.parseInt(minutes);
        if(m>59)throw new IllegalArgumentException("Минуты должны быть от 00 до 59");
        if(h==0&&m==0)throw new IllegalArgumentException("Время выполнения должно быть больше нуля");
        return new Duration(h,m);
    }
    public record Result(String submissionId,boolean reviewSaved){}
    public record Prepared(Path path,String filename) implements AutoCloseable {public void close(){if(path!=null)try{Files.deleteIfExists(path);}catch(IOException e){path.toFile().deleteOnExit();System.getLogger(WorkSubmission.class.getName()).log(System.Logger.Level.WARNING,"Не удалось удалить временный файл отправки");}}}
    public static Prepared prepare(Form form)throws IOException {
        if(form.files().isEmpty())return new Prepared(null,"");
        long total=0;for(Path p:form.files()){if(!Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)||Files.isSymbolicLink(p))throw new IOException("Недоступный файл: "+p.getFileName());total+=Files.size(p);if(total>LIMIT)throw new IOException("Лимит вложений 100 МиБ");}
        boolean zip=form.files().size()>1||form.files().getFirst().getFileName().toString().toLowerCase(Locale.ROOT).matches(".*\\.(txt|csv)");
        Path temp=Files.createTempFile("pw-submission-",zip?".zip":".bin");boolean ok=false;
        try{long remaining=LIMIT;Set<String> names=new HashSet<>();try(OutputStream raw=Files.newOutputStream(temp);OutputStream out=zip?new ZipOutputStream(raw):raw){for(Path p:form.files()){
            String base=safeName(p.getFileName().toString()),name=base;int suffix=2;while(!names.add(name.toLowerCase(Locale.ROOT)))name=(suffix++)+"-"+base;
            if(zip)((ZipOutputStream)out).putNextEntry(new ZipEntry(name));try(InputStream in=Files.newInputStream(p,LinkOption.NOFOLLOW_LINKS)){byte[] b=new byte[8192];for(int n;(n=in.read(b))!=-1;){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Отменено");remaining-=n;if(remaining<0)throw new IOException("Лимит вложений 100 МиБ");out.write(b,0,n);}}if(zip)((ZipOutputStream)out).closeEntry();
        }}ok=true;return new Prepared(temp,zip?"Orbita_"+(form.type()==1?"LAB_":"HW_")+form.homeworkId()+".zip":safeName(form.files().getFirst().getFileName().toString()));}finally{if(!ok)Files.deleteIfExists(temp);}
    }
    static String safeName(String name){String s=name.replaceAll("[\\p{Cntrl}/\\\\:]","_");return s.isBlank()||s.equals(".")||s.equals("..")?"attachment":s;}
}
