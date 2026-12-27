package com.bookworm.api.model;

import jakarta.validation.constraints.NotNull;

public record ShippingMethodResponse(
        @NotNull String code,
        @NotNull String name,
        @NotNull ActiveStatus status
) {
}
