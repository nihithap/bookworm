package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/**
 * @param price Monetary amount.
 */
public record ShippingOption(
        @NotNull String code,
        @NotNull String name,
        @NotNull @Valid Money price,
        @Valid DeliveryEstimate deliveryEstimate
) {
}
