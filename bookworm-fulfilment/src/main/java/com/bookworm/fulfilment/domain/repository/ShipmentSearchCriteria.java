package com.bookworm.fulfilment.domain.repository;

import com.bookworm.fulfilment.domain.model.ShipmentStatus;
import lombok.Builder;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/**
 * Filters for listing shipments (order tracking, warehouse and carrier back-office). Every field is optional.
 *
 * @param orderId          shipments of this order
 * @param statuses         shipment is in any of these statuses
 * @param carrierId        shipment is handled by this carrier
 * @param shippingMethodId shipment uses this shipping method
 * @param trackingNumber   exact carrier tracking number
 * @param deliveredFrom    delivered at or after this instant
 * @param deliveredTo      delivered before this instant (exclusive)
 */
@Builder(toBuilder = true)
public record ShipmentSearchCriteria(
        UUID orderId,
        Set<ShipmentStatus> statuses,
        UUID carrierId,
        UUID shippingMethodId,
        String trackingNumber,
        Instant deliveredFrom,
        Instant deliveredTo) {

    public ShipmentSearchCriteria {
        if (deliveredFrom != null && deliveredTo != null && deliveredFrom.isAfter(deliveredTo)) {
            throw new IllegalArgumentException("deliveredFrom must not be after deliveredTo");
        }
    }
}
