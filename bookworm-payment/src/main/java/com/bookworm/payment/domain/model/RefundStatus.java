package com.bookworm.payment.domain.model;

/** Allowed values of {@code payment.refund.status} (CHECK constraint). */
public enum RefundStatus {
    REQUESTED,
    PROCESSING,
    COMPLETED,
    FAILED
}
