package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

/**
 * @param book Compact book reference used inside carts, digital entitlements and moderation items.
 * @param unitPrice Monetary amount.
 * @param lineTotal Monetary amount.
 */
public record CheckoutItemResponse(
        @NotNull UUID editionId,
        @NotNull @Valid BookMini book,
        @NotNull @Min(1) Integer quantity,
        @NotNull @Valid Money unitPrice,
        @NotNull @Valid Money lineTotal
) {
}
