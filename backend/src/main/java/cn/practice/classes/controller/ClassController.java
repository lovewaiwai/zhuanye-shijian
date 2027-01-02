package cn.practice.classes.controller;

import cn.practice.identity.service.*;
import cn.practice.identity.service.Access.User;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
import static org.springframework.http.HttpStatus.*;

@RestController
@Profile("db")
@RequestMapping("/api/classes")
public class ClassController {
    private final JdbcTemplate db;
    private final Access access;
    private final Accounts accounts;

    public ClassController(JdbcTemplate db, Access access, Accounts accounts) {
        this.db=db;
        this.access=access;
        this.accounts=accounts;
    }

    public record Form(@NotBlank @Size(max=128) String name, @Min(1900) @Max(2200) int grade,
                       @NotBlank @Size(max=64) String major, long teacherId) {}
    public record Student(String username, String displayName) {}
    public record Batch(Long courseId, @NotEmpty @Size(max=200) List<@NotNull Student> students) {}
    public record Result(String username,String status,String password) {}

    // 选课只需班级基本信息。绑定前不向其他教师返回名单或课程详情。
    @GetMapping("/options")
    public List<Map<String,Object>> options() {
        access.require("ADMIN","TEACHER");
        return db.queryForList("""
            SELECT t.id,t.name,t.grade,t.major,u.display_name AS teacherName
            FROM teaching_class t LEFT JOIN app_user u ON u.id=t.teacher_id
            ORDER BY t.grade DESC,t.major,t.name,t.id
            """);
    }

    @GetMapping("/teachers")
    public List<Map<String,Object>> teachers() {
        access.require("ADMIN","TEACHER");
        return db.queryForList("SELECT id,username,display_name AS displayName FROM app_user WHERE role='TEACHER' AND enabled=1");
    }

    @PostMapping
    @Transactional
    public Map<String,Long> add(@Valid @RequestBody Form form) {
        User u=access.require("ADMIN","TEACHER");
        if (u.role().equals("TEACHER") && u.id()!=form.teacherId())
            throw new ResponseStatusException(FORBIDDEN,"教师只能为自己建班");
        if (access.users("WHERE id=? AND enabled=1 AND role='TEACHER'",form.teacherId()).isEmpty())
            throw new ResponseStatusException(BAD_REQUEST,"请选择在职教师");
        db.update("INSERT INTO teaching_class(name,grade,teacher_id,major) VALUES(?,?,?,?)",
            form.name().strip(),form.grade(),form.teacherId(),form.major().strip());
        return Map.of("id", db.queryForObject("SELECT LAST_INSERT_ID()", Long.class));
    }

    private static final String SUMMARY="""
        SELECT t.id,t.name,t.grade,t.major,t.teacher_id AS teacherId,a.display_name AS teacherName,
        t.created_at AS createdAt,(SELECT COUNT(*) FROM class_student WHERE class_id=t.id) AS studentCount
        FROM teaching_class t LEFT JOIN app_user a ON a.id=t.teacher_id
        """;

    @GetMapping
    public List<Map<String,Object>> list() {
        var u=access.require("ADMIN","TEACHER","STUDENT");
        String order=" ORDER BY grade DESC,t.name,t.id";
        return switch(u.role()) {
            case "ADMIN" -> db.queryForList(SUMMARY+order);
            case "STUDENT" -> db.queryForList(SUMMARY+" WHERE t.id IN (SELECT class_id FROM class_student WHERE student_id=?)"+order,u.id());
            default -> db.queryForList(SUMMARY+"""
                 WHERE t.teacher_id=? OR EXISTS(SELECT 1 FROM course_class cc JOIN course c ON c.id=cc.course_id
                 WHERE cc.class_id=t.id AND c.teacher_id=?)
                """+order,u.id(),u.id());
        };
    }

    private enum Operation { VIEW, MANAGE, PREVIEW, IMPORT }

    private void authorize(long id, Operation operation, Long course) {
        boolean write=operation==Operation.MANAGE || operation==Operation.IMPORT;
        var user=access.require("ADMIN","TEACHER","STUDENT");
        var owners=db.queryForList("SELECT teacher_id FROM teaching_class WHERE id=?"+(write ? " FOR UPDATE" : ""),Long.class,id);
        if (owners.isEmpty()) throw new ResponseStatusException(NOT_FOUND,"未找到班级");
        if (operation==Operation.IMPORT || operation==Operation.PREVIEW) {
            if (course==null) throw new ResponseStatusException(BAD_REQUEST,"请选择课程");
            access.checkCourse(course,id);
            if (!user.role().equals("STUDENT")) return;
        } else if (user.role().equals("ADMIN") || Objects.equals(owners.get(0),user.id())) return;
        if (operation==Operation.VIEW) {
            if (user.role().equals("STUDENT") && access.member(id,user.id())) return;
            if (user.role().equals("TEACHER") && Boolean.TRUE.equals(db.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM course_class cc JOIN course c ON c.id=cc.course_id
                WHERE cc.class_id=? AND c.teacher_id=?)
                """,Boolean.class,id,user.id()))) return;
        }
        throw new ResponseStatusException(FORBIDDEN,"无权操作该班级");
    }

    public record CourseAccess(long courseId,long classId,long userId,String role) {}

    @GetMapping("/{id}/courses/{courseId}/access")
    public CourseAccess courseAccess(@PathVariable long id,@PathVariable long courseId) {
        var viewer=access.checkCourse(courseId,id);
        return new CourseAccess(courseId,id,viewer.id(),viewer.role());
    }

    @GetMapping("/{id}")
    public Map<String,Object> detail(@PathVariable long id) {
        authorize(id,Operation.VIEW,null);
        var data=db.queryForMap(SUMMARY+" WHERE t.id=?",id);
        boolean student=access.current().role().equals("STUDENT");
        data.put("students",student ? List.of() : db.queryForList("""
            SELECT u.id,u.username,u.display_name AS displayName,u.enabled FROM class_student s
            JOIN app_user u ON u.id=s.student_id WHERE class_id=? ORDER BY u.username
            """,id));
        data.put("courses",db.queryForList("""
            SELECT c.id,c.name,c.teacher_id AS teacherId FROM course c JOIN course_class cc ON c.id=cc.course_id WHERE class_id=?
            """,id));
        return data;
    }

    @DeleteMapping("/{id}/students/{studentId}")
    @Transactional
    public void remove(@PathVariable long id,@PathVariable long studentId) {
        authorize(id,Operation.MANAGE,null);
        if (db.update("DELETE FROM class_student WHERE class_id=? AND student_id=?",id,studentId)==0)
            throw new ResponseStatusException(NOT_FOUND,"该学生不在班级中");
    }

    @PostMapping("/{id}/students")
    @Transactional
    public List<Result> link(@PathVariable long id,@RequestBody Student student) {
        authorize(id,Operation.MANAGE,null);
        return importRows(id,List.of(student),Operation.MANAGE);
    }

    @PostMapping("/{id}/imports/preview")
    @Transactional(readOnly=true)
    public List<Result> preview(@PathVariable long id,@Valid @RequestBody Batch batch) {
        authorize(id,Operation.PREVIEW,batch.courseId());
        return importRows(id,batch.students(),Operation.PREVIEW);
    }

    @PostMapping("/{id}/imports")
    @Transactional
    public List<Result> batch(@PathVariable long id,@Valid @RequestBody Batch batch) {
        authorize(id,Operation.IMPORT,batch.courseId());
        return importRows(id,batch.students(),Operation.IMPORT);
    }

    private List<Result> importRows(long id,List<Student> rows,Operation operation) {
        boolean preview=operation==Operation.PREVIEW;
        boolean create=operation!=Operation.MANAGE;
        var seen=new HashSet<String>();
        var results=new ArrayList<Result>();
        for (var row:rows) {
            String code=Objects.toString(row.username(),"").strip();
            String name=Objects.toString(row.displayName(),"").strip();
            if (!code.matches("[a-zA-Z0-9_.-]{2,64}")) {
                results.add(new Result(code,"学号格式错误",null));
                continue;
            }
            if (!seen.add(code.toLowerCase(Locale.ROOT))) {
                results.add(new Result(code,"名单重复",null));
                continue;
            }
            var users=access.users("WHERE username=?",code);
            String temp=null;
            long studentId;
            if (users.isEmpty()) {
                if (!create || name.isBlank() || name.length()>64) {
                    results.add(new Result(code,create ? "新生需填写有效姓名" : "学生账号不存在",null));
                    continue;
                }
                if (preview) {
                    results.add(new Result(code,"待创建",null));
                    continue;
                }
                temp=accounts.temporary();
                studentId=accounts.create(code,name,"STUDENT",temp,true);
            } else {
                var student=users.get(0);
                if (!student.role().equals("STUDENT") || !student.enabled() || !name.isEmpty() && !name.equals(student.displayName())) {
                    results.add(new Result(code,"身份或姓名不符，或已停用",null));
                    continue;
                }
                studentId=student.id();
            }
            if (access.member(id,studentId)) {
                results.add(new Result(code,"已在班中",null));
                continue;
            }
            if (preview) {
                results.add(new Result(code,"待关联",null));
                continue;
            }
            db.update("INSERT INTO class_student(class_id,student_id) VALUES(?,?)",id,studentId);
            results.add(new Result(code,temp==null?"已关联":"已创建",temp));
        }
        return results;
    }
}