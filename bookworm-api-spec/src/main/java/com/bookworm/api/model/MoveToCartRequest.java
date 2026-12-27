package com.bookworm.api.model;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

/**
 * @param editionId Must be an edition of the item's book.
 * @param quantity Cart rules apply: 1 to the store maximum per line, 1 for eBooks.
 */
public record MoveToCartRequest(
        @NotNull UUID editionId,
        @Min(1) Integer quantity,
        Boolean removeFromWishlist
) {
    public MoveToCartRequest {
        quantity = quantity == null ? 1 : quantity;
        removeFromWishlist = removeFromWishlist == null ? true : removeFromWishlist;
    }
}
