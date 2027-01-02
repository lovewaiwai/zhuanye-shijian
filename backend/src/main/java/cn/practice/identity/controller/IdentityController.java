package cn.practice.identity.controller;

import cn.practice.identity.service.*;
import cn.practice.identity.service.Access.User;
import jakarta.servlet.http.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
import static org.springframework.http.HttpStatus.*;

@RestController
@Profile("db")
@RequestMapping("/api")
public class IdentityController {
    private final Access access;
    private final Accounts accounts;
    private final JdbcTemplate db;

    public IdentityController(Access access, Accounts accounts, JdbcTemplate db) {
        this.access=access;
        this.accounts=accounts;
        this.db=db;
    }

    @Bean
    ApplicationRunner bootstrap(@Value("${ADMIN_PASSWORD:}") String password) {
        return args -> {
            if (!password.isBlank() && access.users("WHERE role='ADMIN'").isEmpty())
                accounts.create("admin","系统管理员","ADMIN",password,false);
        };
    }

    public record Input(String username,String displayName,String password,String role,String email,String oldPassword) {}

    @PostMapping("/sessions")
    public User login(@RequestBody Input input, HttpServletRequest request) {
        var rows=access.users("WHERE username=? AND enabled=1", input.username());
        if (rows.isEmpty()) throw new ResponseStatusException(UNAUTHORIZED,"账号或密码错误");
        User user=rows.get(0);
        var auth=db.queryForMap("SELECT password_hash,auth_version FROM app_user WHERE id=?",user.id());
        if (!accounts.matches(input.password(),(String)auth.get("password_hash")))
            throw new ResponseStatusException(UNAUTHORIZED,"账号或密码错误");
        var previous=request.getSession(false);
        if (previous!=null) previous.invalidate();
        var session=request.getSession();
        session.setAttribute("uid",user.id());
        session.setAttribute("version",auth.get("auth_version"));
        return user;
    }

    @DeleteMapping("/sessions/current")
    public void logout(HttpServletRequest request) {
        var session=request.getSession(false);
        if (session!=null) session.invalidate();
    }

    @PostMapping("/teachers")
    public void register(@RequestBody Input input) {
        accounts.create(input.username(),input.displayName(),"TEACHER",input.password(),false);
    }

    @GetMapping("/users/me")
    public User me() { return access.current(); }

    @PutMapping("/users/me")
    public User profile(@RequestBody Input input) {
        var user=access.require("ADMIN","TEACHER","STUDENT");
        if (input.displayName()==null || input.displayName().isBlank() || input.displayName().length()>64
            || input.email()!=null && (input.email().length()>128 || !input.email().matches("^$|[^@\\s]+@[^@\\s]+\\.[^@\\s]+")))
            throw new ResponseStatusException(BAD_REQUEST,"姓名或邮箱格式错误");
        db.update("UPDATE app_user SET display_name=?,email=? WHERE id=?", input.displayName().strip(),input.email(),user.id());
        return me();
    }

    @PutMapping("/users/me/password")
    public void password(@RequestBody Input input,HttpSession session) {
        var u=access.current();
        var old=db.queryForObject("SELECT password_hash FROM app_user WHERE id=?",String.class,u.id());
        if (!accounts.matches(input.oldPassword(),old) || Objects.equals(input.oldPassword(),input.password()))
            throw new ResponseStatusException(BAD_REQUEST,"原密码不正确或新旧密码相同");
        if (db.update("UPDATE app_user SET password_hash=?,auth_version=auth_version+1,must_change=0 WHERE id=? AND password_hash=?",
            accounts.hash(input.password()),u.id(),old)==0) throw new ResponseStatusException(CONFLICT,"请重新登录");
        session.invalidate();
    }

    @GetMapping("/users")
    public List<User> users() {
        access.require("ADMIN");
        return access.users("ORDER BY id DESC");
    }

    @PostMapping("/users")
    public void add(@RequestBody Input input) {
        access.require("ADMIN");
        accounts.create(input.username(),input.displayName(),input.role(),input.password(),true);
    }

    @PatchMapping("/users/{id}")
    public void enable(@PathVariable long id,@RequestBody Map<String,Boolean> body) {
        if (access.require("ADMIN").id()==id || body.get("enabled")==null)
            throw new ResponseStatusException(BAD_REQUEST,"请检查目标账号");
        if (db.update("UPDATE app_user SET enabled=?,auth_version=auth_version+1 WHERE id=?",body.get("enabled"),id)==0)
            throw new ResponseStatusException(NOT_FOUND,"账号不存在");
    }

    @PostMapping("/users/{id}/resets")
    public Map<String,String> reset(@PathVariable long id) {
        if (access.require("ADMIN").id()==id) throw new ResponseStatusException(BAD_REQUEST,"请用个人改密");
        String temp=accounts.temporary();
        if (db.update("UPDATE app_user SET password_hash=?,must_change=1,auth_version=auth_version+1 WHERE id=?",accounts.hash(temp),id)==0)
            throw new ResponseStatusException(NOT_FOUND,"账号不存在");
        return Map.of("password",temp);
    }
}