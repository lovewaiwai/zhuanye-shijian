package cn.practice.identity.service;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import java.security.SecureRandom;
import java.util.*;
import static org.springframework.http.HttpStatus.*;

@Service
@Profile("db")
public class Accounts {
    private final JdbcTemplate db;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
    private final SecureRandom random = new SecureRandom();

    public Accounts(JdbcTemplate db) { this.db = db; }

    public String temporary() {
        byte[] bytes = new byte[12];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public String hash(String password) {
        if (password == null || password.isBlank() || password.length()<8 || password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>72)
            throw new ResponseStatusException(BAD_REQUEST,"密码至少 8 个字符，最多 72 字节");
        return encoder.encode(password);
    }

    public boolean matches(String password, String hash) {
        return password != null && password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length<=72
            && encoder.matches(password,hash);
    }

    public long create(String username, String name, String role, String password, boolean temporary) {
        if (username==null || !username.matches("[a-zA-Z0-9_.-]{2,64}") || name==null || name.isBlank()
            || name.length()>64 || role==null || !Set.of("ADMIN","TEACHER","STUDENT").contains(role))
            throw new ResponseStatusException(BAD_REQUEST,"请检查账号、姓名和角色");
        db.update("INSERT INTO app_user(username,display_name,role,password_hash,must_change) VALUES(?,?,?,?,?)",
            username, name.strip(), role, hash(password), temporary);
        return db.queryForObject("SELECT id FROM app_user WHERE username=?", Long.class, username);
    }
}