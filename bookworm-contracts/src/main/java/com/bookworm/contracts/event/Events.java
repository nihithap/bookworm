package com.bookworm.contracts.event;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Integration events between modules. They are published inside the producer's transaction and handled
 * synchronously by {@code @EventListener} methods in the consumer, so producer and consumer commit or roll back together.
 */
public final class Events {

    private Events() {
    }

    // ---- ordering -> others ----

    /** Order created, payment still open. */
    public record OrderPlaced(UUID orderId, UUID memberId) {
    }

    /** Order became CONFIRMED (payment captured or COD accepted). */
    public record OrderConfirmed(UUID orderId, UUID memberId, boolean hasDigitalLines) {
    }

    /** Order cancelled. Listeners release holds and refund whatever was captured. */
    public record OrderCancelled(UUID orderId, UUID memberId, String reason) {
    }

    // ---- payment -> ordering ----

    /** A payment was created for the order and is waiting for the customer or the gateway. */
    public record PaymentInitiated(UUID paymentId, UUID orderId) {
    }

    public record PaymentCaptured(UUID paymentId, UUID orderId, BigDecimal amount, boolean cashOnDelivery) {
    }

    public record PaymentFailed(UUID paymentId, UUID orderId, String reason) {
    }

    /** A refund finished. {@code fullyRefunded} is true when refunds now cover everything captured. */
    public record RefundCompleted(UUID refundId, UUID paymentId, UUID orderId, UUID returnRequestId,
                                  BigDecimal amount, boolean fullyRefunded) {
    }

    // ---- fulfilment -> ordering ----

    public record ShipmentHandedOver(UUID orderId, UUID shipmentId) {
    }

    /** {@code orderFullyDelivered} is true when every physical unit of the order has been delivered. */
    public record ShipmentDelivered(UUID orderId, UUID shipmentId, boolean orderFullyDelivered) {
    }

    public record ReturnPickupScheduled(UUID returnRequestId) {
    }

    public record ReturnShipmentReceived(UUID returnRequestId) {
    }
}
