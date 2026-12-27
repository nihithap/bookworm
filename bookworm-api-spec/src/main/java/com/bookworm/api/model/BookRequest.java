package com.bookworm.api.model;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.Set;
import java.util.UUID;

/**
 * @param slug Generated from `title` when absent. Unique.
 * @param authorIds Order is the display order.
 * @param primaryCategoryId Must be one of `categoryIds`.
 * @param coverImageUrl Absolute https URL.
 */
public record BookRequest(
        @NotNull @Size(min = 1, max = 300) String title,
        @Size(max = 300) String subtitle,
        @Size(max = 320) @Pattern(regexp = "^[a-z0-9]+(-[a-z0-9]+)*$") String slug,
        @Size(max = 20000) String description,
        @NotNull UUID publisherId,
        @NotNull @Size(min = 1, max = 10) Set<@NotNull UUID> authorIds,
        @NotNull @Size(min = 1, max = 5) Set<@NotNull UUID> categoryIds,
        @NotNull UUID primaryCategoryId,
        @Size(max = 500) @Pattern(regexp = "(?s)^https://.*") String coverImageUrl
) {
    public BookRequest {
        authorIds = authorIds == null ? null : java.util.Collections.unmodifiableSet(new java.util.LinkedHashSet<>(authorIds));
        categoryIds = categoryIds == null ? null : java.util.Collections.unmodifiableSet(new java.util.LinkedHashSet<>(categoryIds));
    }
}
