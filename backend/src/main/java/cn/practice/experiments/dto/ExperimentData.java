package cn.practice.experiments.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.OffsetDateTime;
import java.util.List;

public final class ExperimentData {
    private ExperimentData() {}

    public record Teacher(long id, String username, boolean demo) {}
    public record SchoolClass(long id, String name) {}
    public record Course(long id, String name, List<SchoolClass> classes) {}
    public record Options(Teacher teacher, List<Course> courses) {}
    public record TestCase(
        @NotNull @Size(max=131072) String inputData,
        @NotNull @Size(max=65536) String expectedOutput,
        @NotNull @Min(0) @Max(10000) Integer score,
        @NotNull Boolean sample
    ) {}
    public record Form(
        @NotNull @Positive Long courseId,
        @NotBlank @Size(max=200) String title,
        @NotNull @Size(max=20000) String description,
        @Size(max=4000) String inputDescription,
        @Size(max=4000) String outputDescription,
        @NotNull @Pattern(regexp="EASY|MEDIUM|HARD") String difficulty,
        OffsetDateTime startTime, OffsetDateTime endTime,
        @NotNull @Min(1) @Max(10000) Integer totalScore,
        @NotNull @Min(100) @Max(10000) Integer timeLimitMs,
        @NotNull @Size(max=100) List<@NotNull @Positive Long> classIds,
        @NotNull @Size(max=100) List<@NotNull @Positive Long> knowledgePointIds,
        @NotNull @Size(max=100) List<@Valid @NotNull TestCase> cases,
        OffsetDateTime updatedAt
    ) {}
    public record Detail(long id, Form form, String status, boolean submitted) {}
    public record Summary(long id, String title, String course, String classes, String difficulty,
        String status, OffsetDateTime endTime, int caseCount, int submitted, int students) {}
    public record Page(List<Summary> items, long total) {}
    public record Revision(@NotNull OffsetDateTime updatedAt) {}
}
