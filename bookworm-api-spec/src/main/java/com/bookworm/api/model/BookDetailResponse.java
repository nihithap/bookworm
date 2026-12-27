package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Book card shown on the home, browse and search pages.
 * @param coverImageUrl May be {@code null}.
 * @param shortDescription May be {@code null}.
 * @param wishlisted Null for guests. May be {@code null}.
 * @param subtitle May be {@code null}.
 * @param description May be {@code null}.
 * @param primaryCategory Genre tag shown on the book card.
 * @param publishedAt May be {@code null}.
 */
public record BookDetailResponse(
        @NotNull UUID id,
        @NotNull String title,
        @NotNull @Pattern(regexp = "^[a-z0-9]+(-[a-z0-9]+)*$") String slug,
        String coverImageUrl,
        String shortDescription,
        @NotNull List<@Valid AuthorRef> authors,
        @NotNull @Valid PublisherRef publisher,
        @NotNull List<@Valid CategoryRef> genres,
        @NotNull @Valid EditionSummary defaultEdition,
        @NotNull List<BookFormat> formats,
        @Valid RatingSummary rating,
        Boolean wishlisted,
        String subtitle,
        String description,
        @Valid CategoryRef primaryCategory,
        List<@Valid EditionResponse> editions,
        @NotNull BookStatus status,
        Instant publishedAt,
        Map<String, Object> relatedCounts,
        @NotNull Integer version,
        Instant createdAt,
        Instant updatedAt
) {
    public BookDetailResponse {
        authors = authors == null ? java.util.Collections.emptyList() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(authors));
        genres = genres == null ? java.util.Collections.emptyList() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(genres));
        formats = formats == null ? java.util.Collections.emptyList() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(formats));
        editions = editions == null ? java.util.Collections.emptyList() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(editions));
        relatedCounts = relatedCounts == null ? java.util.Collections.emptyMap() : java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(relatedCounts));
    }
}
