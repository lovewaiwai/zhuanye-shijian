package cn.practice.identity.controller;

import org.springframework.context.annotation.*;
import org.springframework.web.servlet.config.annotation.*;
import org.springframework.web.servlet.HandlerInterceptor;
import jakarta.servlet.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.web.server.ResponseStatusException;
import java.util.Map;

@Configuration
@Profile("db")
@RestControllerAdvice(basePackages={"cn.practice.identity","cn.practice.classes"})
public class IdentityConfig implements WebMvcConfigurer {
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest req,HttpServletResponse res,Object handler) throws Exception {
                res.setHeader("Cache-Control","no-store");
                if (!req.getMethod().equals("GET") && !"1".equals(req.getHeader("X-Teaching"))) {
                    res.sendError(403);
                    return false;
                }
                return true;
            }
        }).addPathPatterns("/api/users/**","/api/classes/**","/api/sessions/**","/api/teachers","/api/courses/*/classes/*/imports");
    }

    @ExceptionHandler(ResponseStatusException.class)
    public org.springframework.http.ResponseEntity<?> error(ResponseStatusException ex) {
        return org.springframework.http.ResponseEntity.status(ex.getStatusCode()).body(Map.of("message",ex.getReason()));
    }

    @ExceptionHandler(org.springframework.web.bind.MethodArgumentNotValidException.class)
    @ResponseStatus(org.springframework.http.HttpStatus.BAD_REQUEST)
    public Map<String,String> invalidForm(org.springframework.web.bind.MethodArgumentNotValidException ex) {
        var field=ex.getBindingResult().getFieldError();
        String tip=field==null ? "请检查输入" : switch(field.getField()) {
            case "students" -> "请提供 1 至 200 行学生信息";
            case "grade" -> "请填写有效的入学年级";
            case "major" -> "请填写专业，最多 64 个字符";
            case "name" -> "请填写班级名称，最多 128 个字符";
            default -> "请检查表单字段";
        };
        return Map.of("message",tip);
    }

    @ExceptionHandler(DuplicateKeyException.class)
    @ResponseStatus(org.springframework.http.HttpStatus.CONFLICT)
    public Map<String,String> duplicate() { return Map.of("message","账号或班级已存在，请核对后重试"); }
}