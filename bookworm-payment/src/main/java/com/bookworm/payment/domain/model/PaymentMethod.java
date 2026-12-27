package com.bookworm.payment.domain.model;

/** Allowed values of {@code payment.payment.payment_method} (CHECK constraint). */
public enum PaymentMethod {
    CARD,
    UPI,
    NET_BANKING,
    WALLET,
    COD
}
