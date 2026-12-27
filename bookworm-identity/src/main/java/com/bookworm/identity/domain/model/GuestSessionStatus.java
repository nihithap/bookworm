package com.bookworm.identity.domain.model;

/** Allowed values of {@code identity.guest_session.status} (CHECK constraint). */
public enum GuestSessionStatus {
    ACTIVE,
    CONVERTED,
    EXPIRED
}
