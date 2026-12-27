package com.bookworm.fulfilment.domain.model;

/** Allowed values of {@code fulfilment.digital_entitlement.status} (CHECK constraint). */
public enum EntitlementStatus {
    ACTIVE,
    REVOKED,
    EXPIRED
}
