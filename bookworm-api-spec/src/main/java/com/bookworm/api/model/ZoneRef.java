package com.bookworm.api.model;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record ZoneRef(
        @NotNull UUID id,
        @NotNull String code
) {
}
