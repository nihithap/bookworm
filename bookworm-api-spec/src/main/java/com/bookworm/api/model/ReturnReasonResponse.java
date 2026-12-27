package com.bookworm.api.model;

import jakarta.validation.constraints.NotNull;

public record ReturnReasonResponse(
        @NotNull String code,
        @NotNull String description
) {
}
