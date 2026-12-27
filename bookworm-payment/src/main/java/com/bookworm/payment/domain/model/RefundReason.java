package com.bookworm.payment.domain.model;

/** Allowed values of {@code payment.refund.reason} (CHECK constraint). */
public enum RefundReason {
    ORDER_CANCELLED,
    RETURN,
    GATEWAY_ERROR,
    GOODWILL
}
