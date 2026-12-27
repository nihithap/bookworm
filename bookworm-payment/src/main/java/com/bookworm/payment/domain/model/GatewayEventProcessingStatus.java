package com.bookworm.payment.domain.model;

/** Allowed values of {@code payment.gateway_event.processing_status} (CHECK constraint). */
public enum GatewayEventProcessingStatus {
    RECEIVED,
    PROCESSED,
    IGNORED,
    FAILED
}
