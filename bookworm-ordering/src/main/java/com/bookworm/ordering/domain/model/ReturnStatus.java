package com.bookworm.ordering.domain.model;

/** Allowed values of {@code ordering.return_request.status} (CHECK constraint). */
public enum ReturnStatus {
    REQUESTED,
    APPROVED,
    REJECTED,
    PICKUP_SCHEDULED,
    IN_TRANSIT,
    RECEIVED,
    COMPLETED
}
