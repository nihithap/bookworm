package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import java.util.List;
import java.util.UUID;

/**
 * @param trackingNumber May be {@code null}.
 * @param trackingUrl May be {@code null}.
 * @param events Ordered by `occurredAt` descending.
 */
public record TrackingResponse(
        @NotNull UUID shipmentId,
        @NotNull ShipmentStatus status,
        String trackingNumber,
        String trackingUrl,
        @NotNull List<@Valid TrackingEvent> events
) {
    public TrackingResponse {
        events = events == null ? java.util.Collections.emptyList() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(events));
    }
}
