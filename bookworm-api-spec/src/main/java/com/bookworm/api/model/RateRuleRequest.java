package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.util.UUID;

/**
 * @param maxWeightGrams Greater than `minWeightGrams`. Band is `[min, max)` and must not overlap another band
 *       of the same card, zone and method.
 * @param price Amount at least 0.00. Currency must equal the rate card currency.
 * @param slaMaxDays Not less than `slaMinDays`.
 */
public record RateRuleRequest(
        @NotNull UUID zoneId,
        @NotNull @Pattern(regexp = "^[A-Z0-9_]{2,30}$") String shippingMethodCode,
        @NotNull @Min(0) Integer minWeightGrams,
        @NotNull @Min(1) Integer maxWeightGrams,
        @NotNull @Valid Money price,
        @NotNull @Min(0) Integer slaMinDays,
        @NotNull @Min(0) Integer slaMaxDays
) {
}
