package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

/**
 * @param book Compact book reference used inside carts, digital entitlements and moderation items.
 * @param unitPrice Snapshot price taken when the line was added or last refreshed.
 * @param currentPrice Monetary amount.
 * @param lineTotal Monetary amount.
 */
public record CartItemResponse(
        @NotNull UUID id,
        @NotNull @Valid EditionSummary edition,
        @NotNull @Valid BookMini book,
        @NotNull @Min(1) Integer quantity,
        @NotNull @Valid Money unitPrice,
        @NotNull @Valid Money currentPrice,
        @NotNull Boolean priceChanged,
        @NotNull @Valid Money lineTotal,
        @NotNull Boolean available,
        @NotNull @Min(1) Integer maxQuantity
) {
}
