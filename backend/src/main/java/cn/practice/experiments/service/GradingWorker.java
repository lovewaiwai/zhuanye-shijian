package cn.practice.experiments.service;

import cn.practice.experiments.dto.StudentData.*;
import cn.practice.experiments.judge.CppJudge;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.*;

@Component
@Profile("sqlserver")
@EnableScheduling
public class GradingWorker {
    private static final Logger log=LoggerFactory.getLogger(GradingWorker.class);
    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    private final CppJudge judge;

    public GradingWorker(JdbcTemplate db,TransactionTemplate tx,CppJudge judge) {
        this.db=db;
        this.tx=tx;
        this.judge=judge;
    }

    // Local single worker. Recover unfinished jobs on restart. Committed results are never retried.
    @jakarta.annotation.PostConstruct
    void recover() {
        db.update("UPDATE experiment_submission SET status='PENDING',started_at=NULL WHERE status='JUDGING' AND language='cpp17'");
    }

    @Scheduled(fixedDelay=800)
    public void next() {
        var jobs=db.query("""
            SELECT TOP 1 s.id,e.id,s.source_code,e.time_limit_ms
            FROM experiment_submission s JOIN experiment e ON s.experiment_id=e.id
            WHERE s.status='PENDING' AND s.language='cpp17' ORDER BY s.id
            """,(r,n)->new Job(r.getLong(1),r.getLong(2),r.getString(3),r.getInt(4)));
        if (jobs.isEmpty()) return;
        Job job=jobs.get(0);
        if (db.update("""
            UPDATE experiment_submission SET status='JUDGING',started_at=SYSDATETIMEOFFSET()
            WHERE id=? AND status='PENDING'
            """,job.id())!=1) return;
        try {
            grade(job);
        } catch (RuntimeException ex) {
            log.warn("Submission {} interrupted: {}",job.id(),ex.getClass().getSimpleName());
            db.update("""
                UPDATE experiment_submission SET status='SE',score=NULL,finished_at=SYSDATETIMEOFFSET(),
                compile_message=N'评测服务异常，本次不计分，请检查 Docker 后重试。'
                WHERE id=? AND status='JUDGING'
                """,job.id());
        }
    }

    private void grade(Job job) {
        var built=judge.compile(job.source());
        if (built.binary()==null) {
            if (!Set.of("CE","COMPILE_TIMEOUT").contains(built.output().status())) throw new IllegalStateException();
            finish(job,built.output(),built.output().status(),List.of());
            return;
        }
        var tests=db.query("""
            SELECT id,input_data,expected_output,score FROM experiment_case WHERE experiment_id=? ORDER BY sort_order
            """,(r,n)->new Test(r.getLong(1),r.getString(2),r.getString(3),r.getInt(4)),job.experimentId());
        if (tests.isEmpty()) throw new IllegalStateException();
        List<Mark> marks=new ArrayList<>();
        String overall="AC";
        for (Test test:tests) {
            var out=judge.run(built.binary(),test.input(),job.limitMs());
            String status=out.status();
            if ("OK".equals(status)) status=normalize(out.stdout()).equals(normalize(test.expected()))?"AC":"WA";
            if (!status.equals("AC") && overall.equals("AC")) overall=status;
            marks.add(new Mark(test.id(),status,status.equals("AC")?test.score():0,out.ms(),out.stdout(),out.stderr()));
        }
        finish(job,built.output(),overall,marks);
    }

    // Preserve significant spaces and blank lines. Accept CRLF and an optional final newline.
    static String normalize(String text) {
        return text.replace("\r\n","\n").replace('\r','\n').replaceFirst("\\n\\z","");
    }

    private void finish(Job job,CppJudge.Output compile,String status,List<Mark> marks) {
        tx.executeWithoutResult(ignored->{
            int score=0,passed=0,millis=0;
            for (Mark mark:marks) {
                db.update("""
                    INSERT INTO experiment_result(experiment_id,submission_id,case_id,status,actual_output,
                        error_message,execution_time_ms,score) VALUES(?,?,?,?,?,?,?,?)
                    """,job.experimentId(),job.id(),mark.caseId(),mark.status(),mark.output(),mark.error(),mark.ms(),mark.score());
                score+=mark.score();
                if (mark.status().equals("AC")) passed++;
                millis+=mark.ms();
            }
            if (db.update("""
                UPDATE experiment_submission SET status=?,score=?,passed_count=?,compile_message=?,
                  compile_time_ms=?,execution_time_ms=?,finished_at=SYSDATETIMEOFFSET()
                WHERE id=? AND status='JUDGING'
                """,status,score,passed,compile.stderr(),compile.ms(),millis,job.id())!=1)
                throw new IllegalStateException("Unexpected job state");
        });
    }
}
