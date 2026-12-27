package com.bookworm.fulfilment.application.listener;

import com.bookworm.contracts.event.Events.OrderCancelled;
import com.bookworm.contracts.event.Events.OrderConfirmed;
import com.bookworm.fulfilment.application.service.DigitalEntitlementService;
import com.bookworm.fulfilment.application.service.ShipmentService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Reacts to order events inside the publisher's transaction. */
@Component
@RequiredArgsConstructor
public class FulfilmentEventListener {

    private final DigitalEntitlementService entitlements;
    private final ShipmentService shipments;

    @EventListener
    public void on(OrderConfirmed e) {
        if (e.hasDigitalLines()) {
            entitlements.grantForOrder(e.orderId());
        }
    }

    @EventListener
    public void on(OrderCancelled e) {
        shipments.cancelUnshipped(e.orderId());
        entitlements.revokeForOrder(e.orderId());
    }
}
