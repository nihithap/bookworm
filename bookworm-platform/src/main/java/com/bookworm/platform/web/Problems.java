package com.bookworm.platform.web;

import com.bookworm.api.model.ErrorDetail;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;

/**
 * Builds the RFC 9457 problem details every failure is answered with.
 *
 * <p>Standard members: {@code type} ({@code urn:problem-type:bookworm:<code>}), {@code title}, {@code status},
 * {@code detail} and {@code instance} (the request path). Extension members: {@code code} (the stable
 * {@code ErrorCode}), {@code timestamp}, {@code correlationId} and {@code details[]}. {@code message} and {@code path}
 * repeat {@code detail} and {@code instance}, so clients written against the original error envelope keep working.
 */
public final class Problems {

    /** Media type of every error body. */
    public static final MediaType MEDIA_TYPE = MediaType.APPLICATION_PROBLEM_JSON;

    static final String TYPE_PREFIX = "urn:problem-type:bookworm:";

    /** Value of {@code WWW-Authenticate} on every 401 (RFC 9110 section 15.5.2). */
    public static final String CHALLENGE = "Bearer";

    private Problems() {
    }

    public static ProblemDetail create(HttpStatus status, String code, String message, String path,
                                       String correlationId, List<ErrorDetail> details) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, message);
        problem.setType(URI.create(TYPE_PREFIX + code.toLowerCase(Locale.ROOT).replace('_', '-')));
        problem.setTitle(title(code));
        if (path != null && !path.isEmpty()) {
            try {
                problem.setInstance(URI.create(path));
            } catch (IllegalArgumentException e) {
                // a path that is not a valid URI is still reported in the "path" member
            }
        }
        problem.setProperty("timestamp", Instant.now());
        problem.setProperty("code", code);
        problem.setProperty("message", message);
        problem.setProperty("path", path == null ? "" : path);
        problem.setProperty("correlationId", correlationId);
        problem.setProperty("details", details == null ? List.of() : details);
        return problem;
    }

    /** {@code VALIDATION_FAILED} becomes {@code Validation failed}. */
    static String title(String code) {
        String words = code.toLowerCase(Locale.ROOT).replace('_', ' ');
        return Character.toUpperCase(words.charAt(0)) + words.substring(1);
    }
}
