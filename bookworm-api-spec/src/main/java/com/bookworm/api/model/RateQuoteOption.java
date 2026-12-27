package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

/**
 * @param price Monetary amount.
 */
public record RateQuoteOption(
        @NotNull String methodCode,
        @NotNull String methodName,
        @NotNull @Valid Money price,
        @NotNull @Min(0) Integer slaMinDays,
        @NotNull @Min(0) Integer slaMaxDays,
        @NotNull LocalDate estimatedDeliveryFrom,
        @NotNull LocalDate estimatedDeliveryTo
) {
}
