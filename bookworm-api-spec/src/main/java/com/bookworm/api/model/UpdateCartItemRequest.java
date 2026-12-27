package com.bookworm.api.model;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * @param quantity Same bounds as when adding. Use the delete operation to remove a line; 0 is rejected.
 */
public record UpdateCartItemRequest(
        @NotNull @Min(1) Integer quantity
) {
}
