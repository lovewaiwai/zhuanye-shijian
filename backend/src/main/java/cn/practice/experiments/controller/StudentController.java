package cn.practice.experiments.controller;

import cn.practice.experiments.dto.StudentData.*;
import cn.practice.experiments.judge.CppJudge;
import cn.practice.experiments.mapper.StudentMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.springframework.http.HttpStatus.*;

@RestController
@Profile("sqlserver")
@RequestMapping("/api/student/experiments")
public class StudentController {
    private final StudentMapper mapper;
    private final CppJudge judge;
    private final String localName;

    public StudentController(StudentMapper mapper,CppJudge judge,
                             @Value("${experiments.local-student:}") String localName) {
        this.mapper=mapper;
        this.judge=judge;
        this.localName=localName;
    }

    private Student current(HttpServletRequest r) {
        var principal=r.getUserPrincipal();
        if (principal!=null) return mapper.student(principal.getName(),false);
        if (!"127.0.0.1".equals(r.getRemoteAddr()) || localName.isBlank())
            throw new ResponseStatusException(FORBIDDEN,"请先登录学生账号");
        return mapper.student(localName,true);
    }

    private String source(Code code) {
        if (code.sourceCode()==null || code.sourceCode().isBlank() || code.sourceCode().getBytes(UTF_8).length>131072)
            throw new ResponseStatusException(BAD_REQUEST,"请输入代码，最多 128 KiB");
        return code.sourceCode();
    }

    @GetMapping
    public Catalog list(HttpServletRequest r) {
        Student s=current(r);
        return new Catalog(s,mapper.tasks(s.id(),null));
    }

    @GetMapping("/{id}")
    public Problem detail(HttpServletRequest r,@PathVariable long id) {
        return mapper.problem(current(r),id);
    }

    @PostMapping("/{id}/runs")
    public CppJudge.Output run(HttpServletRequest r,@PathVariable long id,@RequestBody Code code) {
        var task=mapper.require(current(r).id(),id,true);
        String input=code.stdin()==null?"":code.stdin();
        if (input.getBytes(UTF_8).length>131072) throw new ResponseStatusException(BAD_REQUEST,"输入最多 128 KiB");
        try {
            return judge.preview(source(code),input,task.timeLimitMs());
        } catch (IllegalStateException ex) {
            throw new ResponseStatusException(SERVICE_UNAVAILABLE,"评测环境不可用，请检查 Docker Desktop 和评测镜像");
        }
    }

    @PostMapping("/{id}/submissions")
    @ResponseStatus(ACCEPTED)
    public Map<String,Long> submit(HttpServletRequest r,@PathVariable long id,@RequestBody Code code) {
        return Map.of("id",mapper.submit(current(r).id(),id,source(code)));
    }

    @GetMapping("/{id}/submissions")
    public List<Attempt> history(HttpServletRequest r,@PathVariable long id) {
        return mapper.history(current(r).id(),id);
    }

    @GetMapping("/{id}/submissions/{submission}")
    public Report report(HttpServletRequest r,@PathVariable long id,@PathVariable long submission) {
        return mapper.report(current(r).id(),id,submission);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<?> error(ResponseStatusException ex) {
        return ResponseEntity.status(ex.getStatusCode()).body(Map.of("message",String.valueOf(ex.getReason())));
    }
}
