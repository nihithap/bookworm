package com.bookworm.fulfilment.domain.model;

/** Allowed values of {@code fulfilment.return_shipment.status}, {@code fulfilment.return_tracking_event.status} (CHECK constraint). */
public enum ReturnShipmentStatus {
    PICKUP_SCHEDULED,
    IN_TRANSIT,
    RECEIVED,
    CANCELLED
}
