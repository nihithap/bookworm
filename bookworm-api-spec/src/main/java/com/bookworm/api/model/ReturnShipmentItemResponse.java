package com.bookworm.api.model;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record ReturnShipmentItemResponse(
        @NotNull UUID returnLineId,
        @NotNull String title,
        @NotNull @Min(1) Integer quantity
) {
}
