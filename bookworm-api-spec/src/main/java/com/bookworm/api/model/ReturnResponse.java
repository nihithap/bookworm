package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * @param comment May be {@code null}.
 * @param refundStatus May be {@code null}.
 */
public record ReturnResponse(
        @NotNull UUID id,
        @NotNull String requestNumber,
        @NotNull UUID orderId,
        @NotNull ReturnStatus status,
        @NotNull @Valid ReturnReasonResponse reason,
        String comment,
        @NotNull List<@Valid ReturnLineResponse> lines,
        RefundStatus refundStatus,
        @NotNull Instant createdAt,
        @NotNull Integer version
) {
    public ReturnResponse {
        lines = lines == null ? java.util.Collections.emptyList() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(lines));
    }
}
