package cn.practice.experiments.dto;

import java.time.OffsetDateTime;
import java.util.List;

public final class StudentData {
    private StudentData() {}
    public record Student(long id, boolean demo) {}
    public record Task(long id, String title, String course, String difficulty, String status,
                       OffsetDateTime startTime, OffsetDateTime endTime, int totalScore, Integer bestScore,
                       int attempts, int timeLimitMs, int memoryLimitMb, long classId) {}
    public record Catalog(Student student, List<Task> items) {}
    public record Example(String inputData, String expectedOutput) {}
    public record Problem(Task task, Student student, String description, String inputDescription,
                          String outputDescription, List<Long> knowledgePointIds, List<Example> samples) {}
    public record Code(String sourceCode, String stdin) {}
    public record Attempt(long id, String status, Integer score, int totalScore, int passedCount,
                          int totalCount, OffsetDateTime submittedAt) {}
    public record CaseReport(int number, boolean sample, String status, Integer score,
                             int maxScore, int ms, String output, String error) {}
    public record Report(Attempt attempt, String sourceCode, String message, List<CaseReport> cases) {}
    public record Job(long id, long experimentId, String source, int limitMs) {}
    public record Test(long id, String input, String expected, int score) {}
    public record Mark(long caseId, String status, int score, int ms, String output, String error) {}
}
