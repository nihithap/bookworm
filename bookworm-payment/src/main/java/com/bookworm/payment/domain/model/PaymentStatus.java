package com.bookworm.payment.domain.model;

/** Allowed values of {@code payment.payment.status} (CHECK constraint). */
public enum PaymentStatus {
    INITIATED,
    AUTHORISED,
    CAPTURED,
    PARTIALLY_REFUNDED,
    REFUNDED,
    FAILED,
    CANCELLED
}
