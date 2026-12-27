package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

/**
 * @param price Monetary amount.
 */
public record RateRuleResponse(
        @NotNull UUID id,
        @NotNull UUID rateCardId,
        @NotNull @Valid ZoneRef zone,
        @NotNull @Valid ShippingMethod shippingMethod,
        @NotNull @Min(0) Integer minWeightGrams,
        @NotNull @Min(1) Integer maxWeightGrams,
        @NotNull @Valid Money price,
        @NotNull @Min(0) Integer slaMinDays,
        @NotNull @Min(0) Integer slaMaxDays,
        @NotNull Integer version
) {

    public record ShippingMethod(
            @NotNull String code
    ) {
    }
}
