package com.bookworm.api.model;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;

/**
 * @param failureCode May be {@code null}.
 * @param failureMessage May be {@code null}.
 * @param completedAt May be {@code null}.
 */
public record PaymentAttemptResponse(
        @NotNull @Min(1) Integer attemptNumber,
        @NotNull String status,
        String failureCode,
        String failureMessage,
        Instant completedAt
) {
}
