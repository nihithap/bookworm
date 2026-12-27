package com.bookworm.platform.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.bookworm.api.model.ErrorDetail;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;

class ProblemsTest {

    @Test
    void buildsAnRfc9457Body() {
        ErrorDetail detail = new ErrorDetail("email", "REQUIRED", "must not be blank");

        ProblemDetail problem = Problems.create(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Invalid input",
                "/api/v1/auth/register", "corr-1", List.of(detail));

        assertThat(problem.getStatus()).isEqualTo(400);
        assertThat(problem.getType()).hasToString("urn:problem-type:bookworm:validation-failed");
        assertThat(problem.getTitle()).isEqualTo("Validation failed");
        assertThat(problem.getDetail()).isEqualTo("Invalid input");
        assertThat(problem.getInstance()).hasToString("/api/v1/auth/register");
        assertThat(problem.getProperties()).containsEntry("code", "VALIDATION_FAILED")
                .containsEntry("message", "Invalid input")
                .containsEntry("path", "/api/v1/auth/register")
                .containsEntry("correlationId", "corr-1")
                .containsEntry("details", List.of(detail))
                .containsKey("timestamp");
    }

    @Test
    void missingPathAndDetailsGetSafeDefaults() {
        ProblemDetail problem = Problems.create(HttpStatus.FORBIDDEN, "FORBIDDEN", "No", null, null, null);

        assertThat(problem.getInstance()).isNull();
        assertThat(problem.getProperties()).containsEntry("path", "").containsEntry("details", List.of());
    }

    @Test
    void aPathThatIsNotAUriIsKeptOnlyInThePathMember() {
        ProblemDetail problem = Problems.create(HttpStatus.NOT_FOUND, "NOT_FOUND", "Gone", "/a b", "c", List.of());

        assertThat(problem.getInstance()).isNull();
        assertThat(problem.getProperties()).containsEntry("path", "/a b");
    }

    @Test
    void mediaTypeIsProblemJson() {
        assertThat(Problems.MEDIA_TYPE).hasToString("application/problem+json");
    }
}
