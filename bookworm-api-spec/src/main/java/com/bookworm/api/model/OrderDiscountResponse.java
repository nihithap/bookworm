package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/**
 * @param code May be {@code null}.
 * @param points May be {@code null}.
 * @param amount Monetary amount.
 */
public record OrderDiscountResponse(
        @NotNull Type type,
        String code,
        Integer points,
        @NotNull @Valid Money amount
) {

    public enum Type {
        COUPON,
        GIFT_POINTS
    }
}
