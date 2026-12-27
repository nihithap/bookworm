package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/**
 * Recalculated on every checkout mutation.
 * @param subtotal Monetary amount.
 * @param tax Monetary amount.
 * @param shipping Monetary amount.
 * @param couponDiscount Monetary amount.
 * @param giftPointsDiscount Monetary amount.
 * @param total Monetary amount.
 */
public record PricingBreakdown(
        @NotNull @Valid Money subtotal,
        @NotNull @Valid Money tax,
        @NotNull @Valid Money shipping,
        @NotNull @Valid Money couponDiscount,
        @NotNull @Valid Money giftPointsDiscount,
        @NotNull @Valid Money total
) {
}
