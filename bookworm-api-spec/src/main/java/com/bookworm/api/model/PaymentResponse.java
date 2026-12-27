package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * @param amount Monetary amount.
 * @param refundedAmount Derived from completed refunds.
 * @param capturedAt May be {@code null}.
 * @param gateway May be {@code null}.
 */
public record PaymentResponse(
        @NotNull UUID id,
        @NotNull UUID orderId,
        @NotNull PaymentMethod method,
        @NotNull PaymentStatus status,
        @NotNull @Valid Money amount,
        @NotNull @Valid Money refundedAmount,
        Instant capturedAt,
        List<@Valid PaymentAttemptResponse> attempts,
        @Valid PaymentGatewayInfo gateway,
        @NotNull Integer version,
        @NotNull Instant createdAt
) {
    public PaymentResponse {
        attempts = attempts == null ? java.util.Collections.emptyList() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(attempts));
    }
}
