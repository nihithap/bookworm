package com.bookworm.catalog.domain.model;

/** Allowed values of {@code catalog.edition.availability_status} (CHECK constraint). */
public enum AvailabilityStatus {
    IN_STOCK,
    OUT_OF_STOCK,
    PRE_ORDER,
    DISCONTINUED
}
