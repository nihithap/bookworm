package com.bookworm.api.model;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record ShipmentItemResponse(
        @NotNull UUID orderLineId,
        @NotNull String title,
        @NotNull @Min(1) Integer quantity
) {
}
