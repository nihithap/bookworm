package com.bookworm.api.model;

import jakarta.validation.constraints.NotNull;

public record LanguageResponse(
        @NotNull String code,
        @NotNull String name
) {
}
