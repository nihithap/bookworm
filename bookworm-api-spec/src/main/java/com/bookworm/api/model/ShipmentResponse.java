package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * @param carrier May be {@code null}.
 * @param trackingNumber May be {@code null}.
 * @param trackingUrl May be {@code null}.
 * @param estimatedDeliveryFrom May be {@code null}.
 * @param estimatedDeliveryTo May be {@code null}.
 * @param handedOverAt May be {@code null}.
 * @param deliveredAt May be {@code null}.
 */
public record ShipmentResponse(
        @NotNull UUID id,
        @NotNull String shipmentNumber,
        @NotNull UUID orderId,
        @NotNull ShipmentStatus status,
        @NotNull @Valid CarrierRef shippingMethod,
        @Valid CarrierRef carrier,
        String trackingNumber,
        String trackingUrl,
        @NotNull List<@Valid ShipmentItemResponse> items,
        LocalDate estimatedDeliveryFrom,
        LocalDate estimatedDeliveryTo,
        Instant handedOverAt,
        Instant deliveredAt,
        @NotNull Integer version,
        @NotNull Instant createdAt
) {
    public ShipmentResponse {
        items = items == null ? java.util.Collections.emptyList() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(items));
    }
}
