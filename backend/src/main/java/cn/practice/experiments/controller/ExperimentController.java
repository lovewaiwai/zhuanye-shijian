package cn.practice.experiments.controller;

import cn.practice.experiments.dto.ExperimentData.*;
import cn.practice.experiments.mapper.ExperimentMapper;
import cn.practice.experiments.service.ExperimentService;
import jakarta.validation.Valid;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.Map;
import static org.springframework.http.HttpStatus.*;

@RestController
@Profile("sqlserver")
@RequestMapping("/api/experiments")
public class ExperimentController {
    private final ExperimentMapper mapper;
    private final String localTeacher;
    private final ExperimentService service;
    public ExperimentController(ExperimentMapper mapper, ExperimentService service,
                                @Value("${experiments.local-teacher:}") String localTeacher) {
        this.service=service;
        this.mapper=mapper;
        this.localTeacher=localTeacher;
    }

    private Teacher teacher(HttpServletRequest request) {
        var principal=request.getUserPrincipal();
        boolean demo=principal==null;
        if (demo && (localTeacher.isBlank() || !request.getRemoteAddr().equals("127.0.0.1")))
            throw new ResponseStatusException(FORBIDDEN,"请使用教师账号登录");
        return mapper.teacher(demo ? localTeacher : principal.getName(),demo)
            .orElseThrow(()->new ResponseStatusException(FORBIDDEN,"没有教师权限"));
    }

    @GetMapping("/options")
    public Options options(HttpServletRequest request) {
        Teacher current=teacher(request);
        return new Options(current,mapper.courses(current.id()));
    }

    @PostMapping
    @ResponseStatus(CREATED)
    public Detail create(HttpServletRequest r,@Valid @RequestBody Form form) {
        return service.create(teacher(r).id(),form);
    }

    @GetMapping("/{id}")
    public Detail detail(HttpServletRequest r,@PathVariable long id) {
        return service.detail(teacher(r).id(),id);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<?> error(ResponseStatusException ex) {
        return ResponseEntity.status(ex.getStatusCode()).body(Map.of("message",String.valueOf(ex.getReason())));
    }

    @GetMapping
    public Page list(HttpServletRequest r,@RequestParam(defaultValue="") String q,
                     @RequestParam(required=false) Long courseId,@RequestParam(required=false) Long classId,
                     @RequestParam(defaultValue="") String status,@RequestParam(defaultValue="1") int page,
                     @RequestParam(defaultValue="20") int size) {
        if (page<1 || size<1 || size>100 || q.length()>200)
            throw new ResponseStatusException(BAD_REQUEST,"搜索条件或页码超出范围");
        return mapper.list(teacher(r).id(),q,courseId,classId,status,page,size);
    }

    @PutMapping("/{id}")
    public Detail edit(HttpServletRequest r,@PathVariable long id,@Valid @RequestBody Form form) {
        return service.edit(teacher(r).id(),id,form);
    }

    @GetMapping("/{id}/cases")
    public java.util.List<TestCase> cases(HttpServletRequest r,@PathVariable long id) {
        return service.detail(teacher(r).id(),id).form().cases();
    }

    @PostMapping("/{id}/publish")
    public Detail publish(HttpServletRequest r,@PathVariable long id,@Valid @RequestBody Revision rev) {
        return service.changeStatus(teacher(r).id(),id,rev,true);
    }

    @PostMapping("/{id}/withdraw")
    public Detail withdraw(HttpServletRequest r,@PathVariable long id,@Valid @RequestBody Revision rev) {
        return service.changeStatus(teacher(r).id(),id,rev,false);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(NO_CONTENT)
    public void delete(HttpServletRequest r,@PathVariable long id,@Valid @RequestBody Revision rev) {
        service.delete(teacher(r).id(),id,rev);
    }

    @ExceptionHandler(org.springframework.web.bind.MethodArgumentNotValidException.class)
    @ResponseStatus(BAD_REQUEST)
    public Map<String,String> invalid() {
        return Map.of("message","请检查必填项、文本长度、时间限制及用例分值");
    }
}
