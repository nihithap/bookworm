package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.UUID;

/**
 * @param book Book card shown on the home, browse and search pages.
 * @param priceWhenAdded Monetary amount.
 * @param currentPrice Monetary amount.
 */
public record WishlistItemResponse(
        @NotNull UUID id,
        @NotNull @Valid BookSummary book,
        @NotNull Instant addedAt,
        @NotNull @Valid Money priceWhenAdded,
        @NotNull @Valid Money currentPrice,
        @NotNull Boolean priceDropped,
        @NotNull Boolean available
) {
}
