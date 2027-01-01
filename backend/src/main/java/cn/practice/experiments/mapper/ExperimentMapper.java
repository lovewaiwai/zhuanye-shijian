package cn.practice.experiments.mapper;

import cn.practice.experiments.dto.ExperimentData.*;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import java.util.*;

@Repository
@Profile("sqlserver")
public class ExperimentMapper {
    private final JdbcTemplate db;
    public ExperimentMapper(JdbcTemplate db) { this.db=db; }

    public Optional<Teacher> teacher(String name, boolean demo) {
        return db.query("SELECT id,username FROM app_user WHERE username=? AND LOWER(role)='teacher'",
            (r,n)->new Teacher(r.getLong(1),r.getString(2),demo),name).stream().findFirst();
    }

    public List<Course> courses(long teacher) {
        Map<Long, Course> courses=new LinkedHashMap<>();
        db.query("""
            SELECT c.id,c.name,t.id,t.name FROM course c
            LEFT JOIN course_class cc ON cc.course_id=c.id
            LEFT JOIN teaching_class t ON t.id=cc.class_id
            WHERE c.teacher_id=? ORDER BY c.id,t.id
            """, r->{
                long id=r.getLong(1);
                if (!courses.containsKey(id)) courses.put(id,new Course(id,r.getString(2),new ArrayList<>()));
                if (r.getObject(3)!=null) courses.get(id).classes().add(new SchoolClass(r.getLong(3),r.getString(4)));
            },teacher);
        return List.copyOf(courses.values());
    }

    public Form form(long teacher, long id, boolean lock) {
        String hint = lock ? " WITH (UPDLOCK,HOLDLOCK)" : "";
        String sql = "SELECT e.* FROM experiment e" + hint + """
             JOIN course c ON e.course_id=c.id
             WHERE e.id=? AND e.teacher_id=? AND c.teacher_id=?
            """;
        var rows=db.query(sql,(r,n)->new Form(r.getLong("course_id"),r.getString("title"),
            r.getString("description"),r.getString("input_description"),r.getString("output_description"),
            r.getString("difficulty"),r.getObject("start_time",java.time.OffsetDateTime.class),
            r.getObject("end_time",java.time.OffsetDateTime.class),r.getInt("total_score"),
            r.getInt("time_limit_ms"),List.of(),List.of(),List.of(),
            r.getObject("updated_at",java.time.OffsetDateTime.class)),id,teacher,teacher);
        if (rows.isEmpty()) throw new org.springframework.web.server.ResponseStatusException(
            org.springframework.http.HttpStatus.NOT_FOUND,"实验不存在或不属于当前教师");
        var row=rows.get(0);
        var classes=db.queryForList("SELECT class_id FROM experiment_class WHERE experiment_id=? ORDER BY class_id",Long.class,id);
        var points=db.queryForList("SELECT knowledge_point_id FROM experiment_knowledge WHERE experiment_id=? ORDER BY knowledge_point_id",Long.class,id);
        var cases=db.query("""
            SELECT input_data,expected_output,score,is_sample FROM experiment_case
            WHERE experiment_id=? ORDER BY sort_order
            """,(r,n)->new TestCase(r.getString(1),r.getString(2),r.getInt(3),r.getBoolean(4)),id);
        return new Form(row.courseId(),row.title(),row.description(),row.inputDescription(),row.outputDescription(),
            row.difficulty(),row.startTime(),row.endTime(),row.totalScore(),row.timeLimitMs(),
            classes,points,cases,row.updatedAt());
    }

    public static final String STATUS = """
        CASE WHEN e.publish_status='DRAFT' THEN 'DRAFT'
             WHEN SYSDATETIMEOFFSET()<e.start_time THEN 'SCHEDULED'
             WHEN SYSDATETIMEOFFSET()<e.end_time THEN 'ACTIVE' ELSE 'CLOSED' END
        """;

    public String status(long id) {
        return db.queryForObject("SELECT "+STATUS+" FROM experiment e WHERE e.id=?",String.class,id);
    }

    public boolean submitted(long id) {
        return Boolean.TRUE.equals(db.queryForObject("""
            SELECT CASE WHEN EXISTS(SELECT 1 FROM experiment_submission WHERE experiment_id=?) THEN 1 ELSE 0 END
            """,Boolean.class,id));
    }

    public long insert(long teacher,Form f) {
        return Objects.requireNonNull(db.queryForObject("""
            INSERT INTO experiment(teacher_id,course_id,title,description,input_description,output_description,
              difficulty,start_time,end_time,total_score,time_limit_ms)
            OUTPUT inserted.id VALUES(?,?,?,?,?,?,?,?,?,?,?)
            """,Long.class,teacher,f.courseId(),f.title().strip(),f.description(),f.inputDescription(),
            f.outputDescription(),f.difficulty(),iso(f.startTime()),iso(f.endTime()),f.totalScore(),f.timeLimitMs()));
    }

    private String iso(java.time.OffsetDateTime t) {
        return t==null ? null : t.format(java.time.format.DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    }

    public void children(long id, Form f) {
        for (long classId : f.classIds())
            db.update("INSERT INTO experiment_class(experiment_id,course_id,class_id) VALUES(?,?,?)",id,f.courseId(),classId);
        for (long point : f.knowledgePointIds())
            db.update("INSERT INTO experiment_knowledge(experiment_id,knowledge_point_id) VALUES(?,?)",id,point);
        int i=0;
        for (TestCase c : f.cases())
            db.update("""
                INSERT INTO experiment_case(experiment_id,input_data,expected_output,score,is_sample,sort_order)
                VALUES(?,?,?,?,?,?)
                """,id,c.inputData(),c.expectedOutput(),c.score(),c.sample(),++i);
    }

    // Advance the revision even for two writes in the same millisecond.
    private static final String TOUCH = """
        updated_at=CASE WHEN updated_at>=CAST(SYSDATETIMEOFFSET() AS datetimeoffset(3))
            THEN DATEADD(millisecond,1,updated_at) ELSE SYSDATETIMEOFFSET() END
        """;

    public void clearChildren(long id) {
        db.update("DELETE FROM experiment_case WHERE experiment_id=?",id);
        db.update("DELETE FROM experiment_class WHERE experiment_id=?",id);
        db.update("DELETE FROM experiment_knowledge WHERE experiment_id=?",id);
    }

    public void update(long id,Form f) {
        db.update("""
            UPDATE experiment SET course_id=?,title=?,description=?,input_description=?,output_description=?,
            difficulty=?,start_time=?,end_time=?,total_score=?,time_limit_ms=?,
            """+TOUCH+" WHERE id=?",f.courseId(),f.title().strip(),f.description(),f.inputDescription(),
            f.outputDescription(),f.difficulty(),iso(f.startTime()),iso(f.endTime()),f.totalScore(),f.timeLimitMs(),id);
    }

    public void changeStatus(long id,boolean publish) {
        db.update("UPDATE experiment SET publish_status=?,"+TOUCH+" WHERE id=?",publish?"PUBLISHED":"DRAFT",id);
    }

    public void delete(long id) {
        db.update("DELETE FROM experiment WHERE id=?",id);
    }

    public Page list(long teacher,String q,Long courseId,Long classId,String status,int page,int size) {
        var args=new ArrayList<Object>(List.of(teacher,teacher));
        String filter=" FROM experiment e JOIN course c ON c.id=e.course_id WHERE e.teacher_id=? AND c.teacher_id=?";
        if (!q.isBlank()) {
            filter+=" AND CHARINDEX(?,e.title)>0";
            args.add(q.strip());
        }
        if (courseId!=null) {
            filter+=" AND e.course_id=?";
            args.add(courseId);
        }
        if (classId!=null) {
            filter+=" AND EXISTS(SELECT 1 FROM experiment_class x WHERE x.experiment_id=e.id AND x.class_id=?)";
            args.add(classId);
        }
        if (!status.isBlank()) {
            filter+=" AND ("+STATUS+")=?";
            args.add(status);
        }
        long total=Objects.requireNonNull(db.queryForObject("SELECT COUNT_BIG(*)"+filter,Long.class,args.toArray()));
        args.add((long)(page-1)*size);
        args.add(size);
        String select="""
            SELECT e.id,e.title,c.name,e.difficulty,e.end_time,
              (SELECT STRING_AGG(t.name,N'、') WITHIN GROUP (ORDER BY t.id)
                 FROM experiment_class ec JOIN teaching_class t ON t.id=ec.class_id WHERE ec.experiment_id=e.id) AS classes,
              (SELECT COUNT(*) FROM experiment_case a WHERE a.experiment_id=e.id) AS cases,
              (SELECT COUNT(DISTINCT s.student_id) FROM experiment_submission s WHERE s.experiment_id=e.id) AS submitted,
              (SELECT COUNT(DISTINCT m.student_id) FROM experiment_class b
                 JOIN class_student m ON m.class_id=b.class_id WHERE b.experiment_id=e.id) AS students,
            """+STATUS+" AS phase";
        var items=db.query(select+filter+" ORDER BY e.updated_at DESC,e.id DESC OFFSET ? ROWS FETCH NEXT ? ROWS ONLY",
            (r,n)->new Summary(r.getLong("id"),r.getString("title"),r.getString("name"),r.getString("classes"),
                r.getString("difficulty"),r.getString("phase"),r.getObject("end_time",java.time.OffsetDateTime.class),
                r.getInt("cases"),r.getInt("submitted"),r.getInt("students")),args.toArray());
        return new Page(items,total);
    }
}
