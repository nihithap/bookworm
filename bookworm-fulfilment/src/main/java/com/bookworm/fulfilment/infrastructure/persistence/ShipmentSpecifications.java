package com.bookworm.fulfilment.infrastructure.persistence;

import com.bookworm.common.persistence.Specs;
import com.bookworm.fulfilment.domain.model.Shipment;
import com.bookworm.fulfilment.domain.repository.ShipmentSearchCriteria;
import org.springframework.data.jpa.domain.Specification;

final class ShipmentSpecifications {

    private ShipmentSpecifications() {
    }

    static Specification<Shipment> matching(ShipmentSearchCriteria c) {
        return Specs.<Shipment>eq("orderId", c.orderId())
                .and(Specs.in("status", c.statuses()))
                .and(Specs.eq("carrier.id", c.carrierId()))
                .and(Specs.eq("shippingMethod.id", c.shippingMethodId()))
                .and(Specs.eq("trackingNumber", blankToNull(c.trackingNumber())))
                .and(Specs.inRange("deliveredAt", c.deliveredFrom(), c.deliveredTo()));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
