package cn.practice.experiments.mapper;

import cn.practice.experiments.dto.StudentData.*;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.*;
import static org.springframework.http.HttpStatus.*;

@Repository
@Profile("sqlserver")
public class StudentMapper {
    private final JdbcTemplate db;
    public StudentMapper(JdbcTemplate db) { this.db = db; }

    public Student student(String name, boolean demo) {
        return db.query("SELECT id FROM app_user WHERE username=? AND LOWER(role)='student'",
            (r,n)->new Student(r.getLong(1),demo),name).stream().findFirst()
            .orElseThrow(()->new ResponseStatusException(FORBIDDEN,"请使用学生账号登录"));
    }

    // Each student sees a published experiment once even if enrolled in two assigned classes.
    public List<Task> tasks(long student, Long id) {
        String sql = """
            SELECT e.id,e.title,c.name,e.difficulty,e.start_time,e.end_time,e.total_score,e.time_limit_ms,
                   e.memory_limit_mb,enrolled.class_id,h.best,h.attempts,
            """ + ExperimentMapper.STATUS + """
                AS phase FROM experiment e JOIN course c ON c.id=e.course_id
            JOIN (SELECT ec.experiment_id,MIN(ec.class_id) class_id
                  FROM experiment_class ec JOIN class_student s ON ec.class_id=s.class_id
                  WHERE s.student_id=? GROUP BY ec.experiment_id) enrolled ON enrolled.experiment_id=e.id
            OUTER APPLY (SELECT MAX(score) best,COUNT(*) attempts FROM experiment_submission
                         WHERE student_id=? AND experiment_id=e.id) h
            WHERE e.publish_status='PUBLISHED'
            """ + (id==null ? " ORDER BY e.end_time,e.id" : " AND e.id=?");
        return db.query(sql,(r,n)->new Task(r.getLong("id"),r.getString("title"),r.getString("name"),
            r.getString("difficulty"),r.getString("phase"),r.getObject("start_time",OffsetDateTime.class),
            r.getObject("end_time",OffsetDateTime.class),r.getInt("total_score"),(Integer)r.getObject("best"),
            r.getInt("attempts"),r.getInt("time_limit_ms"),r.getInt("memory_limit_mb"),r.getLong("class_id")),
            id==null ? new Object[]{student,student} : new Object[]{student,student,id});
    }

    public Task require(long student,long id,boolean active) {
        Task task=tasks(student,id).stream().findFirst()
            .orElseThrow(()->new ResponseStatusException(NOT_FOUND,"实验不存在或未向所在班级发布"));
        if ("SCHEDULED".equals(task.status())) throw new ResponseStatusException(FORBIDDEN,"实验尚未开始");
        if (active && !"ACTIVE".equals(task.status())) throw new ResponseStatusException(CONFLICT,"实验已截止");
        return task;
    }

    @Transactional
    public Problem problem(Student student,long id) {
        Task task=require(student.id(),id,false);
        var samples=db.query("""
            SELECT input_data,expected_output FROM experiment_case
            WHERE experiment_id=? AND is_sample=1 ORDER BY sort_order
            """,(r,n)->new Example(r.getString(1),r.getString(2)),id);
        var points=db.queryForList("""
            SELECT knowledge_point_id FROM experiment_knowledge WHERE experiment_id=? ORDER BY knowledge_point_id
            """,Long.class,id);
        return db.queryForObject("""
            SELECT description,input_description,output_description FROM experiment WHERE id=?
            """,(r,n)->new Problem(task,student,r.getString(1),r.getString(2),r.getString(3),points,samples),id);
    }

    @Transactional
    public long submit(long student,long id,String source) {
        // Serialize with the teacher's withdraw/edit operation, then recheck the deadline.
        db.queryForList("SELECT id FROM experiment WITH (UPDLOCK,HOLDLOCK) WHERE id=?",id);
        Task task=require(student,id,true);
        Integer inFlight=db.queryForObject("""
            SELECT COUNT(*) FROM experiment_submission WHERE experiment_id=? AND student_id=?
                AND status IN ('PENDING','JUDGING')
            """,Integer.class,id,student);
        if (inFlight!=null && inFlight>0) throw new ResponseStatusException(CONFLICT,"已有提交正在评测，请稍后查看记录");
        return Objects.requireNonNull(db.queryForObject("""
            INSERT INTO experiment_submission(experiment_id,class_id,student_id,source_code,total_score,total_count)
            OUTPUT inserted.id
            SELECT ?,?,?,?,?,COUNT(*) FROM experiment_case WHERE experiment_id=?
            """,Long.class,id,task.classId(),student,source,task.totalScore(),id));
    }

    private Attempt attempt(ResultSet r,int n) throws SQLException {
        return new Attempt(r.getLong("id"),r.getString("status"),(Integer)r.getObject("score"),
            r.getInt("total_score"),r.getInt("passed_count"),r.getInt("total_count"),
            r.getObject("submitted_at",OffsetDateTime.class));
    }

    public List<Attempt> history(long student,long id) {
        require(student,id,false);
        return db.query("""
            SELECT id,status,score,total_score,passed_count,total_count,submitted_at
            FROM experiment_submission WHERE experiment_id=? AND student_id=? ORDER BY id DESC
            """,this::attempt,id,student);
    }

    public Report report(long student,long id,long submission) {
        require(student,id,false);
        var summary=db.query("""
            SELECT * FROM experiment_submission WHERE experiment_id=? AND student_id=? AND id=?
            """,(r,n)->new Report(attempt(r,n),r.getString("source_code"),r.getString("compile_message"),List.of()),
            id,student,submission).stream().findFirst()
            .orElseThrow(()->new ResponseStatusException(NOT_FOUND,"没有此提交记录"));
        // Neither the input, expected answer, stdout nor stderr of hidden cases leaves the server.
        var cases=db.query("""
            SELECT c.sort_order,c.is_sample,r.status,r.score,c.score,r.execution_time_ms,
              CASE WHEN c.is_sample=1 THEN r.actual_output END,
              CASE WHEN c.is_sample=1 THEN r.error_message END
            FROM experiment_result r JOIN experiment_case c ON r.case_id=c.id
            WHERE r.submission_id=? ORDER BY c.sort_order
            """,(r,n)->new CaseReport(r.getInt(1),r.getBoolean(2),r.getString(3),(Integer)r.getObject(4),
                r.getInt(5),r.getInt(6),r.getString(7),r.getString(8)),submission);
        return new Report(summary.attempt(),summary.sourceCode(),summary.message(),cases);
    }
}
