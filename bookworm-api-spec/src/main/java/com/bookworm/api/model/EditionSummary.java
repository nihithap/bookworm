package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

/**
 * @param price Monetary amount.
 * @param deliveryEstimate May be {@code null}.
 */
public record EditionSummary(
        @NotNull UUID id,
        @NotNull BookFormat format,
        @NotNull String language,
        @NotNull @Valid Money price,
        @NotNull AvailabilityStatus availabilityStatus,
        @Valid DeliveryEstimate deliveryEstimate
) {
}
