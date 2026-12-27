package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.UUID;

/**
 * @param returnRequestId May be {@code null}.
 * @param amount Monetary amount.
 * @param completedAt May be {@code null}.
 */
public record RefundResponse(
        @NotNull UUID id,
        @NotNull String refundNumber,
        @NotNull UUID paymentId,
        UUID returnRequestId,
        @NotNull @Valid Money amount,
        @NotNull Reason reason,
        @NotNull Destination destination,
        @NotNull RefundStatus status,
        Instant completedAt,
        @NotNull Instant createdAt
) {

    public enum Reason {
        ORDER_CANCELLED,
        RETURN,
        GATEWAY_ERROR,
        GOODWILL
    }

    public enum Destination {
        ORIGINAL_METHOD,
        WALLET
    }
}
