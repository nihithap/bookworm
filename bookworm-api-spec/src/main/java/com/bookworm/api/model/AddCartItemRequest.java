package com.bookworm.api.model;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

/**
 * @param editionId Must exist and belong to a visible, published book.
 * @param quantity Maximum is the store's `max_item_quantity_per_line` (default 10), also after merging with an
 *       existing line. Must be 1 for eBooks.
 */
public record AddCartItemRequest(
        @NotNull UUID editionId,
        @NotNull @Min(1) Integer quantity
) {
}
