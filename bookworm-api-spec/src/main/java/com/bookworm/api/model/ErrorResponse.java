package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.List;

/**
 * Problem Details document (RFC 9457, {@code application/problem+json}) used by every non-2xx response.
 * {@code code}, {@code timestamp}, {@code correlationId} and {@code details} are extension members; {@code message} and
 * {@code path} repeat {@code detail} and {@code instance} for clients written against the original envelope.
 * @param type Problem type, `urn:problem-type:bookworm:<code in kebab-case>`.
 * @param title Short summary of the problem type.
 * @param detail Explanation specific to this occurrence. Same text as `message`.
 * @param instance Request path of this occurrence. Same value as `path`.
 * @param code Stable machine-readable error code, for example `VALIDATION_FAILED` or `CART_LOCKED`.
 * @param message Human-readable message in the language of `Accept-Language`.
 */
public record ErrorResponse(
        String type,
        String title,
        String detail,
        String instance,
        @NotNull Instant timestamp,
        @NotNull @Min(400) @Max(599) Integer status,
        @NotNull String code,
        @NotNull String message,
        @NotNull String path,
        String correlationId,
        List<@Valid ErrorDetail> details
) {
    public ErrorResponse {
        details = details == null ? java.util.Collections.emptyList() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(details));
    }
}
