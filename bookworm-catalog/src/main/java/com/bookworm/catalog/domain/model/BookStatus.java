package com.bookworm.catalog.domain.model;

/** Allowed values of {@code catalog.book.status} (CHECK constraint). */
public enum BookStatus {
    DRAFT,
    PUBLISHED,
    UNPUBLISHED,
    DISCONTINUED
}
