package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import java.util.List;
import java.util.UUID;

/**
 * Compact book reference used inside carts, digital entitlements and moderation items.
 * @param coverImageUrl May be {@code null}.
 */
public record BookMini(
        @NotNull UUID id,
        @NotNull String title,
        String coverImageUrl,
        List<@Valid AuthorRef> authors
) {
    public BookMini {
        authors = authors == null ? java.util.Collections.emptyList() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(authors));
    }
}
