package com.bookworm.cart.domain.model;

/** Allowed values of {@code cart.cart.status} (CHECK constraint). */
public enum CartStatus {
    ACTIVE,
    CHECKING_OUT,
    CONVERTED,
    MERGED,
    ABANDONED
}
