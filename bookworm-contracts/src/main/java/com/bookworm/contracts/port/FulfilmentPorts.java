package com.bookworm.contracts.port;

import com.bookworm.api.model.OrderPaymentRef;
import com.bookworm.api.model.OrderShipmentRef;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** Ports implemented by the payment and fulfilment modules. */
public final class FulfilmentPorts {

    private FulfilmentPorts() {
    }

    /** One way to ship, priced for a destination and a weight. {@code amount} is before any free-shipping rule. */
    public record ShippingOptionView(UUID methodId, String methodCode, String methodName, BigDecimal amount,
                                     int slaMinDays, int slaMaxDays) {
    }

    public interface ShippingQuotePort {

        /**
         * Active methods that have a rate for the destination and weight, cheapest first. Empty when the
         * pincode has no zone, no rule matches or the weight is above every band. Never throws for those
         * cases, so a caller may use the answer inside its own transaction.
         */
        List<ShippingOptionView> quote(UUID storeId, UUID postalAreaId, int totalWeightGrams, UUID currencyId);

        /** Code of a shipping method, or null when unknown. */
        String methodCode(UUID methodId);
    }

    public interface ShipmentViewPort {

        List<OrderShipmentRef> shipmentsOfOrder(UUID orderId);
    }

    public interface PaymentViewPort {

        List<OrderPaymentRef> paymentsOfOrder(UUID orderId);

        /** Refund status per return request id; returns without a refund are absent. */
        java.util.Map<UUID, String> refundStatusOfReturns(java.util.Collection<UUID> returnIds);

        /** Sum of the payments of the order that are AUTHORISED, CAPTURED, PARTIALLY_REFUNDED or REFUNDED. */
        java.math.BigDecimal settledAmount(UUID orderId);

        /** True when a payment of the order is AUTHORISED, CAPTURED or PARTIALLY_REFUNDED. */
        boolean hasSettledPayment(UUID orderId);
    }
}
