package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

/**
 * @param itemCount Total items (maximum 200).
 * @param items One page of `WishlistItemResponse`.
 */
public record WishlistResponse(
        @NotNull UUID id,
        @NotNull @Min(0) Integer itemCount,
        @NotNull @Valid PageOfWishlistItemResponse items
) {
}
