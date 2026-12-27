package com.bookworm.ordering.domain.model;

/** Allowed values of {@code ordering.checkout_session.status} (CHECK constraint). */
public enum CheckoutStatus {
    STARTED,
    ADDRESS_SET,
    SHIPPING_SELECTED,
    READY_TO_PLACE,
    PLACED,
    EXPIRED
}
