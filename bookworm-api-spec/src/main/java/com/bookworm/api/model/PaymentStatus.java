package com.bookworm.api.model;

public enum PaymentStatus {
    INITIATED,
    AUTHORISED,
    CAPTURED,
    PARTIALLY_REFUNDED,
    REFUNDED,
    FAILED,
    CANCELLED
}
