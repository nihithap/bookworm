package com.bookworm.fulfilment.domain.model;

/** Allowed values of {@code fulfilment.shipment.status}, {@code fulfilment.tracking_event.status} (CHECK constraint). */
public enum ShipmentStatus {
    CREATED,
    READY_TO_SHIP,
    HANDED_OVER,
    IN_TRANSIT,
    OUT_FOR_DELIVERY,
    DELIVERED,
    DELIVERY_FAILED,
    RETURNED_TO_SENDER,
    CANCELLED
}
