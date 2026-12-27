package com.bookworm.api.model;

import jakarta.validation.constraints.NotNull;

public record BookFormatResponse(
        @NotNull BookFormat code,
        @NotNull String name,
        @NotNull Boolean digital
) {
}
