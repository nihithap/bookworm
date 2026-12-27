package com.bookworm.api.model;

import jakarta.validation.constraints.NotNull;

/**
 * One field-level problem.
 * @param field May be {@code null}.
 */
public record ErrorDetail(
        String field,
        @NotNull String code,
        @NotNull String message
) {
}
