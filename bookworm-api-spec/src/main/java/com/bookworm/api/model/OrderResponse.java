package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * @param shippingAddress May be {@code null}.
 * @param shippingMethod May be {@code null}.
 * @param pricing Recalculated on every checkout mutation.
 * @param cancelReason May be {@code null}.
 */
public record OrderResponse(
        @NotNull UUID id,
        @NotNull String orderNumber,
        @NotNull OrderStatus status,
        @NotNull Instant placedAt,
        @NotNull List<@Valid OrderLineResponse> lines,
        @Valid OrderAddressResponse shippingAddress,
        String shippingMethod,
        @NotNull @Valid PricingBreakdown pricing,
        @NotNull List<@Valid OrderDiscountResponse> discounts,
        @NotNull List<@Valid OrderPaymentRef> payments,
        @NotNull List<@Valid OrderShipmentRef> shipments,
        String cancelReason,
        @NotNull Set<AllowedAction> allowedActions,
        @NotNull Integer version,
        @NotNull Instant createdAt
) {
    public OrderResponse {
        lines = lines == null ? java.util.Collections.emptyList() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(lines));
        discounts = discounts == null ? java.util.Collections.emptyList() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(discounts));
        payments = payments == null ? java.util.Collections.emptyList() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(payments));
        shipments = shipments == null ? java.util.Collections.emptyList() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(shipments));
        allowedActions = allowedActions == null ? java.util.Collections.emptySet() : java.util.Collections.unmodifiableSet(new java.util.LinkedHashSet<>(allowedActions));
    }

    public enum AllowedAction {
        PAY,
        CANCEL,
        MODIFY,
        RETURN,
        REVIEW
    }
}
