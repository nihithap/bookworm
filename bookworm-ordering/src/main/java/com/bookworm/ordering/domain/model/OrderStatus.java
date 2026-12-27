package com.bookworm.ordering.domain.model;

/** Allowed values of {@code ordering.customer_order.status} (CHECK constraint). */
public enum OrderStatus {
    CREATED,
    PAYMENT_PENDING,
    PAYMENT_FAILED,
    CONFIRMED,
    SHIPPED,
    DELIVERED,
    COMPLETED,
    CANCELLED,
    RETURN_REQUESTED,
    RETURNED,
    REFUNDED
}
