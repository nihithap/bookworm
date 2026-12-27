package com.bookworm.notification.domain.model;

/** Allowed values of {@code notification.notification.status} (CHECK constraint). */
public enum NotificationStatus {
    PENDING,
    SENT,
    FAILED
}
