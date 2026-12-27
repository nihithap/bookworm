package com.bookworm.api.model;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

/**
 * @param quantity Up to the delivered quantity minus the quantity already in other returns.
 */
public record ReturnLineRequest(
        @NotNull UUID orderLineId,
        @NotNull @Min(1) Integer quantity
) {
}
