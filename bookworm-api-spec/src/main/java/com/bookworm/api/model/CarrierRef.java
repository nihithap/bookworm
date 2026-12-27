package com.bookworm.api.model;

import jakarta.validation.constraints.NotNull;

public record CarrierRef(
        @NotNull String code,
        @NotNull String name
) {
}
