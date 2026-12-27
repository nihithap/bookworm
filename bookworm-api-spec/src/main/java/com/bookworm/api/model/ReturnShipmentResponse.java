package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * @param carrier May be {@code null}.
 * @param trackingNumber May be {@code null}.
 * @param pickupScheduledFor May be {@code null}.
 * @param receivedAt May be {@code null}.
 */
public record ReturnShipmentResponse(
        @NotNull UUID id,
        @NotNull String returnShipmentNumber,
        @NotNull UUID returnRequestId,
        @NotNull ReturnShipmentStatus status,
        @Valid CarrierRef carrier,
        String trackingNumber,
        Instant pickupScheduledFor,
        Instant receivedAt,
        @NotNull List<@Valid ReturnShipmentItemResponse> items,
        List<@Valid ReturnTrackingEvent> events,
        @NotNull Integer version
) {
    public ReturnShipmentResponse {
        items = items == null ? java.util.Collections.emptyList() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(items));
        events = events == null ? java.util.Collections.emptyList() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(events));
    }
}
