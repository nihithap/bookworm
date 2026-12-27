package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.util.List;

/**
 * One page of `BookSummary`.
 * @param page Zero-based page index.
 * @param size Page size.
 * @param totalElements Total number of matching elements.
 * @param totalPages Total number of pages.
 * @param query May be {@code null}.
 * @param correctedQuery Did-you-mean suggestion. May be {@code null}.
 * @param facets May be {@code null}.
 */
public record SearchBooksResponse(
        @NotNull @Min(0) Integer page,
        @NotNull @Min(1) @Max(100) Integer size,
        @NotNull @Min(0) Long totalElements,
        @NotNull @Min(0) Integer totalPages,
        @NotNull List<@Valid BookSummary> content,
        String query,
        String correctedQuery,
        @Valid Facets facets
) {
    public SearchBooksResponse {
        content = content == null ? java.util.Collections.emptyList() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(content));
    }
}
