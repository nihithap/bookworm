package com.bookworm.api.model;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

/**
 * @param quantity At most ordered minus already shipped.
 */
public record CreateShipmentItem(
        @NotNull UUID orderLineId,
        @NotNull @Min(1) Integer quantity
) {
}
