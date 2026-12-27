package com.bookworm.api.model;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * Monetary amount.
 * @param amount Decimal string with exactly 2 decimals. Never a floating-point number.
 * @param currency ISO 4217 currency code.
 */
public record Money(
        @NotNull @Pattern(regexp = "^[0-9]+\\.[0-9]{2}$") String amount,
        @NotNull @Pattern(regexp = "^[A-Z]{3}$") String currency
) {
}
