package cn.practice.identity.service;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
import static org.springframework.http.HttpStatus.*;

@Service
@Profile("db")
public class Access {
    public record User(long id, String username, String displayName, String role, String email,
                       boolean enabled, boolean mustChange) {}
    private final JdbcTemplate db;
    private final HttpServletRequest request;

    public Access(JdbcTemplate db, HttpServletRequest request) {
        this.db = db;
        this.request = request;
    }

    public List<User> users(String where, Object... args) {
        return db.query("SELECT id,username,display_name,role,email,enabled,must_change FROM app_user " + where,
            (rs, i) -> new User(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4),
                rs.getString(5), rs.getBoolean(6), rs.getBoolean(7)), args);
    }

    public User current() {
        var s = request.getSession(false);
        if (s != null) {
            var rows = users("WHERE id=? AND auth_version=? AND enabled=1", s.getAttribute("uid"), s.getAttribute("version"));
            if (!rows.isEmpty()) return rows.get(0);
        }
        throw new ResponseStatusException(UNAUTHORIZED, "请重新登录");
    }

    public User require(String... roles) {
        User u = current();
        if (u.mustChange() || !List.of(roles).contains(u.role()))
            throw new ResponseStatusException(FORBIDDEN, u.mustChange() ? "请先修改初始密码" : "无操作权限");
        return u;
    }

    public boolean member(long classId, long studentId) {
        return db.queryForObject("SELECT EXISTS(SELECT 1 FROM class_student WHERE class_id=? AND student_id=?)",
            Boolean.class, classId, studentId);
    }

    public User checkCourse(long courseId, long classId) {
        User u = require("ADMIN","TEACHER","STUDENT");
        var teachers = db.queryForList("""
            SELECT teacher_id FROM course JOIN course_class ON course.id=course_class.course_id
            WHERE course.id=? AND class_id=?
            """, Long.class, courseId, classId);
        if (teachers.isEmpty() || switch (u.role()) {
            case "ADMIN" -> false;
            case "TEACHER" -> teachers.get(0) != u.id();
            default -> !member(classId, u.id());
        }) throw new ResponseStatusException(FORBIDDEN,"无权访问该课程班级");
        return u;
    }
}