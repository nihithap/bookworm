package com.bookworm.payment.application.listener;

import com.bookworm.contracts.event.Events.OrderCancelled;
import com.bookworm.contracts.event.Events.ShipmentDelivered;
import com.bookworm.payment.application.service.PaymentService;
import com.bookworm.payment.application.service.RefundService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Reacts to order and shipment events inside the publisher's transaction. */
@Component
@RequiredArgsConstructor
public class PaymentEventListener {

    private final PaymentService payments;
    private final RefundService refunds;

    /** Closes unfinished payments, then refunds what was already captured. */
    @EventListener
    public void on(OrderCancelled e) {
        payments.cancelOpenPayments(e.orderId());
        refunds.refundCancelledOrder(e.orderId());
    }

    /** Cash on delivery is collected with the last parcel. */
    @EventListener
    public void on(ShipmentDelivered e) {
        if (e.orderFullyDelivered()) {
            payments.captureCashOnDelivery(e.orderId());
        }
    }
}
