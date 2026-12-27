package com.bookworm.api.model;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * @param code ISO 4217 currency code.
 */
public record CurrencyResponse(
        @NotNull @Pattern(regexp = "^[A-Z]{3}$") String code,
        @NotNull String name,
        @NotNull Integer minorUnit
) {
}
