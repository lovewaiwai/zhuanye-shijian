package cn.practice.experiments.judge;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.springframework.http.HttpStatus.TOO_MANY_REQUESTS;
import org.springframework.web.server.ResponseStatusException;

/** Talks only to the two local, single-use Docker images. No host files enter the sandbox. */
@Component
@Profile("sqlserver")
public class CppJudge {
    private final ObjectMapper json;
    private final Semaphore previews = new Semaphore(1);

    public CppJudge(ObjectMapper json) { this.json = json; }

    public record Output(String status, int ms, String stdout, String stderr) {}
    public record Compilation(Output output, String binary) {}

    public Output preview(String source, String stdin, int limit) {
        if (!previews.tryAcquire()) throw new ResponseStatusException(TOO_MANY_REQUESTS, "调试环境忙，请稍后再试");
        try {
            Compilation built = compile(source);
            return built.binary() == null ? built.output() : run(built.binary(), stdin, limit);
        } finally {
            previews.release();
        }
    }

    public Compilation compile(String source) {
        return invoke("compile", Map.of("source",source), 35);
    }

    public Output run(String binary, String input, int limit) {
        return invoke("run", Map.of("binary",binary,"stdin",input,"limit_ms",limit),20).output();
    }

    private Compilation invoke(String phase, Map<String,?> job, int timeout) {
        String name = "practice-" + UUID.randomUUID();
        Process child = null;
        boolean completed = false;
        try {
            child = new ProcessBuilder("docker","run","--pull=never","--rm","-i","--name",name,
                "--network","none","--read-only","--tmpfs","/tmp:rw,exec,nosuid,nodev,size=64m,mode=1777",
                "--user","65534:65534","--cap-drop","ALL","--security-opt","no-new-privileges=true",
                "--cpus","1","--memory","256m","--memory-swap","256m","--pids-limit","32",
                "--ulimit","core=0:0","--ulimit","nofile=64:64","--log-driver","none",
                "--label","practice.local=cpp-judge","practice-cpp:"+phase,phase)
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            Process docker = child;
            // Bound both pipe I/O and process lifetime, independently of the container timer.
            FutureTask<byte[]> exchange = new FutureTask<>(() -> {
                try (var out = docker.getOutputStream()) { json.writeValue(out,job); }
                try (var in = docker.getInputStream()) { return in.readNBytes(12*1024*1024); }
            });
            Thread io = new Thread(exchange,"judge-pipes");
            io.setDaemon(true);
            io.start();
            if (!child.waitFor(timeout,SECONDS) || child.exitValue()!=0) throw new IOException("Docker failed");
            var result = json.readTree(exchange.get(2,SECONDS));
            String status = result.required("status").asText();
            Output output = new Output(status,result.required("ms").asInt(),
                result.path("stdout").asText(""), result.path("stderr").asText(""));
            String binary = status.equals("COMPILED") ? result.required("binary").asText() : null;
            completed = true;
            return new Compilation(output,binary);
        } catch (Exception e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            throw new IllegalStateException("评测环境不可用，请检查 Docker Desktop 和评测镜像",e);
        } finally {
            if (!completed && child!=null) {
                child.destroyForcibly();
                try {
                    var cleanup = new ProcessBuilder("docker","rm","-f",name)
                        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                        .redirectError(ProcessBuilder.Redirect.DISCARD).start();
                    if (!cleanup.waitFor(8,SECONDS)) cleanup.destroyForcibly();
                } catch (IOException ignored) {
                    // Docker may already be offline. --rm also handles normal exits.
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
        }
    }
}
