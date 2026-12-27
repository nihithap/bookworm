package com.bookworm.payment.domain.model;

/** Allowed values of {@code payment.payment_attempt.status} (CHECK constraint). */
public enum PaymentAttemptStatus {
    INITIATED,
    AUTHORISED,
    CAPTURED,
    FAILED,
    CANCELLED
}
