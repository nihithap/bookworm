package com.bookworm.common.model;

/** Allowed values of {@code fulfilment.carrier.status}, {@code fulfilment.rate_card.status}, {@code fulfilment.shipping_method.status}, {@code payment.gateway.status}, {@code store.sales_catalog.status}, {@code store.store.status} (CHECK constraint). */
public enum ActiveStatus {
    ACTIVE,
    INACTIVE
}
