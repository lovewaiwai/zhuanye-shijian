package cn.practice.experiments.service;

import cn.practice.experiments.dto.ExperimentData.*;
import cn.practice.experiments.mapper.ExperimentMapper;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.time.OffsetDateTime;
import java.util.HashSet;
import static org.springframework.http.HttpStatus.*;

@Service
@Profile("sqlserver")
@Transactional(isolation=Isolation.REPEATABLE_READ)
public class ExperimentService {
    private final ExperimentMapper mapper;

    public ExperimentService(ExperimentMapper mapper) { this.mapper=mapper; }

    private void require(boolean valid, String message) {
        if (!valid) throw new ResponseStatusException(BAD_REQUEST,message);
    }

    private void validate(long teacher, Form f) {
        var course=mapper.courses(teacher).stream().filter(c->f.courseId()==c.id()).findFirst()
            .orElseThrow(()->new ResponseStatusException(FORBIDDEN,"无权管理此课程"));
        var available=course.classes().stream().map(SchoolClass::id).toList();
        require(available.containsAll(f.classIds()),"班级不属于所选课程");
        require(new HashSet<>(f.classIds()).size()==f.classIds().size(),"班级重复");
        require(new HashSet<>(f.knowledgePointIds()).size()==f.knowledgePointIds().size(),"知识点重复");
        require(f.startTime()==null || f.endTime()==null || f.startTime().isBefore(f.endTime()),"截止时间必须晚于开始时间");
        require(f.cases().stream().mapToInt(TestCase::score).sum()<=f.totalScore(),"用例分值合计不能超过实验满分");
    }

    public Detail detail(long teacher,long id) {
        return new Detail(id,mapper.form(teacher,id,false),mapper.status(id),mapper.submitted(id));
    }

    public Detail create(long teacher,Form f) {
        validate(teacher,f);
        long id=mapper.insert(teacher,f);
        mapper.children(id,f);
        return detail(teacher,id);
    }

    private Form locked(long teacher,long id,OffsetDateTime revision,boolean draft) {
        Form current=mapper.form(teacher,id,true);
        if (revision==null || !current.updatedAt().isEqual(revision))
            throw new ResponseStatusException(CONFLICT,"实验已更新，请刷新后再操作");
        if (mapper.submitted(id))
            throw new ResponseStatusException(CONFLICT,"已有学生提交，不能修改或删除");
        require(mapper.status(id).equals("DRAFT")==draft,draft?"请先撤回发布":"实验尚未发布");
        return current;
    }

    public Detail edit(long teacher,long id,Form f) {
        locked(teacher,id,f.updatedAt(),true);
        validate(teacher,f);
        mapper.clearChildren(id);
        mapper.update(id,f);
        mapper.children(id,f);
        return detail(teacher,id);
    }

    public Detail changeStatus(long teacher,long id,Revision revision,boolean publish) {
        var f=locked(teacher,id,revision.updatedAt(),publish);
        if (publish) {
            validate(teacher,f);
            require(!f.description().isBlank(),"请填写实验描述");
            require(!f.classIds().isEmpty(),"请至少选择一个班级");
            require(f.startTime()!=null && f.endTime()!=null,"请填写开始及截止时间");
            require(f.endTime().isAfter(OffsetDateTime.now()),"截止时间必须晚于当前时间");
            require(!f.cases().isEmpty(),"请添加测试用例");
            require(f.cases().stream().mapToInt(TestCase::score).sum()==f.totalScore(),"用例分值合计必须等于实验满分");
        }
        mapper.changeStatus(id,publish);
        return detail(teacher,id);
    }

    public void delete(long teacher,long id,Revision revision) {
        locked(teacher,id,revision.updatedAt(),true);
        mapper.clearChildren(id);
        mapper.delete(id);
    }
}
