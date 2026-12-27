package com.bookworm.api.model;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * Monetary amount that must be greater than zero.
 * @param amount Decimal string with exactly 2 decimals, greater than 0.00.
 * @param currency ISO 4217 currency code.
 */
public record PositiveMoney(
        @NotNull @Pattern(regexp = "^(?!0+\\.00$)[0-9]+\\.[0-9]{2}$") String amount,
        @NotNull @Pattern(regexp = "^[A-Z]{3}$") String currency
) {
}
