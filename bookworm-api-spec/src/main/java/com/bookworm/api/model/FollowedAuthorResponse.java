package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

/**
 * @param latestBooks Up to 3 latest books.
 */
public record FollowedAuthorResponse(
        @NotNull @Valid AuthorResponse author,
        @NotNull Instant followedAt,
        @Size(min = 0, max = 3) List<@Valid BookSummary> latestBooks
) {
    public FollowedAuthorResponse {
        latestBooks = latestBooks == null ? java.util.Collections.emptyList() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(latestBooks));
    }
}
