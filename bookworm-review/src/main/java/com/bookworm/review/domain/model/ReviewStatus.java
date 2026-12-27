package com.bookworm.review.domain.model;

/** Allowed values of {@code review.review.status} (CHECK constraint). */
public enum ReviewStatus {
    PENDING_MODERATION,
    PUBLISHED,
    REJECTED,
    REMOVED
}
