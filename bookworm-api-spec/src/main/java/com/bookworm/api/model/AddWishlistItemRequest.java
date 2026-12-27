package com.bookworm.api.model;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

/**
 * @param bookId Must be a published, visible book.
 */
public record AddWishlistItemRequest(
        @NotNull UUID bookId
) {
}
