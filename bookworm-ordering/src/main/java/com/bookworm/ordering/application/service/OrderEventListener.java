package com.bookworm.ordering.application.service;

import com.bookworm.contracts.event.Events.OrderConfirmed;
import com.bookworm.contracts.event.Events.PaymentCaptured;
import com.bookworm.contracts.event.Events.PaymentFailed;
import com.bookworm.contracts.event.Events.PaymentInitiated;
import com.bookworm.contracts.event.Events.RefundCompleted;
import com.bookworm.contracts.event.Events.ReturnPickupScheduled;
import com.bookworm.contracts.event.Events.ReturnShipmentReceived;
import com.bookworm.contracts.event.Events.ShipmentDelivered;
import com.bookworm.contracts.event.Events.ShipmentHandedOver;
import com.bookworm.common.event.DomainEventPublisher;
import com.bookworm.contracts.port.FulfilmentPorts.PaymentViewPort;
import com.bookworm.ordering.domain.model.CustomerOrder;
import com.bookworm.ordering.domain.model.FulfilmentType;
import com.bookworm.ordering.domain.model.OrderStatus;
import com.bookworm.ordering.domain.model.ReturnStatus;
import com.bookworm.ordering.domain.repository.CustomerOrderRepository;
import com.bookworm.ordering.domain.repository.ReturnRequestRepository;
import java.util.EnumSet;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Moves orders and returns when payment and fulfilment report progress. Handlers run inside the publisher's
 * transaction, never throw for an unexpected status (the move is skipped and logged) and are idempotent.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@Transactional
public class OrderEventListener {

    private static final Set<OrderStatus> UNPAID = EnumSet.of(OrderStatus.CREATED, OrderStatus.PAYMENT_PENDING,
            OrderStatus.PAYMENT_FAILED);

    private final CustomerOrderRepository orders;
    private final ReturnRequestRepository returns;
    private final OrderLifecycle lifecycle;
    private final ReturnService returnService;
    private final PaymentViewPort payments;
    private final OrderAssembler assembler;
    private final DomainEventPublisher events;

    @EventListener
    public void on(PaymentInitiated e) {
        orders.lockById(e.orderId()).filter(o -> o.getStatus() == OrderStatus.CREATED
                || o.getStatus() == OrderStatus.PAYMENT_FAILED)
                .ifPresent(o -> lifecycle.move(o, OrderStatus.PAYMENT_PENDING, "Payment started"));
    }

    @EventListener
    public void on(PaymentCaptured e) {
        orders.lockById(e.orderId()).filter(o -> UNPAID.contains(o.getStatus()))
                .filter(o -> payments.settledAmount(o.getId()).compareTo(assembler.total(o)) >= 0).ifPresent(o -> {
            lifecycle.move(o, OrderStatus.CONFIRMED, e.cashOnDelivery() ? "Cash on delivery accepted" : "Payment captured");
            boolean anyDigital = o.getLines().stream().anyMatch(l -> l.getFulfilmentType() == FulfilmentType.DIGITAL);
            boolean allDigital = o.getLines().stream().allMatch(l -> l.getFulfilmentType() == FulfilmentType.DIGITAL);
            events.publish(new OrderConfirmed(o.getId(), o.getMemberId(), anyDigital));
            if (allDigital) {
                lifecycle.move(o, OrderStatus.DELIVERED, "Digital items available");
            }
        });
    }

    @EventListener
    public void on(PaymentFailed e) {
        orders.lockById(e.orderId())
                .filter(o -> o.getStatus() == OrderStatus.CREATED || o.getStatus() == OrderStatus.PAYMENT_PENDING)
                .ifPresent(o -> lifecycle.move(o, OrderStatus.PAYMENT_FAILED, e.reason()));
    }

    @EventListener
    public void on(ShipmentHandedOver e) {
        orders.lockById(e.orderId()).filter(o -> o.getStatus() == OrderStatus.CONFIRMED)
                .ifPresent(o -> lifecycle.move(o, OrderStatus.SHIPPED, "Shipment handed over"));
    }

    @EventListener
    public void on(ShipmentDelivered e) {
        orders.lockById(e.orderId()).ifPresent(o -> {
            if (o.getStatus() == OrderStatus.CONFIRMED) {
                lifecycle.move(o, OrderStatus.SHIPPED, "Shipment delivered");
            }
            if (e.orderFullyDelivered() && o.getStatus() == OrderStatus.SHIPPED) {
                lifecycle.move(o, OrderStatus.DELIVERED, "All shipments delivered");
            }
        });
    }

    @EventListener
    public void on(RefundCompleted e) {
        if (e.returnRequestId() != null) {
            returns.findById(e.returnRequestId()).ifPresent(r -> lifecycle.move(r, ReturnStatus.COMPLETED, "Refund completed"));
        }
        orders.lockById(e.orderId()).filter(o -> o.getStatus() != OrderStatus.CANCELLED).ifPresent(o -> {
            if (e.fullyRefunded()) {
                lifecycle.move(o, OrderStatus.REFUNDED, "Fully refunded");
            } else if (o.getStatus() == OrderStatus.RETURNED || o.getStatus() == OrderStatus.RETURN_REQUESTED) {
                returnService.reopenOrderIfIdle(o);
            }
        });
    }

    @EventListener
    public void on(ReturnPickupScheduled e) {
        returns.findById(e.returnRequestId())
                .ifPresent(r -> lifecycle.move(r, ReturnStatus.PICKUP_SCHEDULED, "Pickup scheduled"));
    }

    @EventListener
    public void on(ReturnShipmentReceived e) {
        returns.findById(e.returnRequestId()).ifPresent(r -> {
            lifecycle.move(r, ReturnStatus.RECEIVED, "Return received");
            CustomerOrder o = r.getCustomerOrder();
            if (o.getStatus() == OrderStatus.RETURN_REQUESTED) {
                lifecycle.move(o, OrderStatus.RETURNED, "Return received");
            }
        });
    }
}
