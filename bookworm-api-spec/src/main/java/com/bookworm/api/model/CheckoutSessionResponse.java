package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * @param expiresAt Refreshed on every call. A session expires after 30 minutes of inactivity.
 * @param shippingRequired False when the cart holds only eBooks.
 * @param shippingAddress May be {@code null}.
 * @param selectedShippingMethod Method code. May be {@code null}.
 * @param coupon May be {@code null}.
 * @param pricing Recalculated on every checkout mutation.
 */
public record CheckoutSessionResponse(
        @NotNull UUID id,
        @NotNull Status status,
        @NotNull Instant expiresAt,
        @NotNull List<@Valid CheckoutItemResponse> items,
        @NotNull Boolean shippingRequired,
        @Valid AddressResponse shippingAddress,
        List<@Valid ShippingOption> availableShippingMethods,
        String selectedShippingMethod,
        @Valid Coupon coupon,
        @Valid GiftPoints giftPoints,
        @NotNull @Valid PricingBreakdown pricing,
        @NotNull Integer version
) {
    public CheckoutSessionResponse {
        items = items == null ? java.util.Collections.emptyList() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(items));
        availableShippingMethods = availableShippingMethods == null ? java.util.Collections.emptyList() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(availableShippingMethods));
    }

    public enum Status {
        STARTED,
        ADDRESS_SET,
        SHIPPING_SELECTED,
        READY_TO_PLACE,
        PLACED,
        EXPIRED
    }

    /**
     * @param discount Monetary amount.
     */
    public record Coupon(
            @NotNull String code,
            @NotNull @Valid Money discount
    ) {
    }

    /**
     * @param discount Monetary amount.
     */
    public record GiftPoints(
            @NotNull @Min(0) Integer redeemed,
            @NotNull @Min(0) Integer available,
            @NotNull @Valid Money discount
    ) {
    }
}
