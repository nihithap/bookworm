package com.bookworm.api.model;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * @param points At most the available balance, and worth no more than the order total after the coupon.
 */
public record RedeemGiftPointsRequest(
        @NotNull @Min(1) Integer points
) {
}
