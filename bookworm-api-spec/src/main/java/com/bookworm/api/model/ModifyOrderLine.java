package com.bookworm.api.model;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

/**
 * @param quantity Up to the store maximum per line.
 */
public record ModifyOrderLine(
        @NotNull UUID orderLineId,
        @NotNull @Min(1) Integer quantity
) {
}
