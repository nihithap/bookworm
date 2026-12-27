package com.bookworm.api.model;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * Pagination metadata returned with every page of results.
 * @param page Zero-based page index.
 * @param size Page size.
 * @param totalElements Total number of matching elements.
 * @param totalPages Total number of pages.
 */
public record PageMetadata(
        @NotNull @Min(0) Integer page,
        @NotNull @Min(1) @Max(100) Integer size,
        @NotNull @Min(0) Long totalElements,
        @NotNull @Min(0) Integer totalPages
) {
}
