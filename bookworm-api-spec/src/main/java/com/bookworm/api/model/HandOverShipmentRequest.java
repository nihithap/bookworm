package com.bookworm.api.model;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/**
 * @param carrierCode Must be an ACTIVE carrier.
 * @param trackingNumber Unique per carrier.
 * @param estimatedDeliveryFrom Not earlier than today.
 * @param estimatedDeliveryTo Not earlier than `estimatedDeliveryFrom`.
 */
public record HandOverShipmentRequest(
        @NotNull @Size(min = 2, max = 30) @Pattern(regexp = "^[A-Z0-9_]+$") String carrierCode,
        @NotNull @Size(min = 1, max = 60) @Pattern(regexp = "^[A-Za-z0-9-]+$") String trackingNumber,
        LocalDate estimatedDeliveryFrom,
        LocalDate estimatedDeliveryTo
) {
}
