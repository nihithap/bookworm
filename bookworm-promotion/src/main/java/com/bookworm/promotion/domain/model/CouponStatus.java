package com.bookworm.promotion.domain.model;

/** Allowed values of {@code promotion.coupon.status} (CHECK constraint). */
public enum CouponStatus {
    DRAFT,
    ACTIVE,
    INACTIVE,
    EXPIRED,
    EXHAUSTED
}
