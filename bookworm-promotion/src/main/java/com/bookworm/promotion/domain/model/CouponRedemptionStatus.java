package com.bookworm.promotion.domain.model;

/** Allowed values of {@code promotion.coupon_redemption.status} (CHECK constraint). */
public enum CouponRedemptionStatus {
    RESERVED,
    REDEEMED,
    RELEASED,
    REVERSED
}
