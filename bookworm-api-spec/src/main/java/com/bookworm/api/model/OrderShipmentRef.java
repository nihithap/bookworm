package com.bookworm.api.model;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;
import java.util.UUID;

/**
 * @param trackingNumber May be {@code null}.
 * @param estimatedDelivery May be {@code null}.
 */
public record OrderShipmentRef(
        @NotNull UUID id,
        @NotNull ShipmentStatus status,
        String trackingNumber,
        LocalDate estimatedDelivery
) {
}
