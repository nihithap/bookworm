package com.bookworm.api.model;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import java.util.UUID;

/**
 * @param parentId Null moves the category to the root. Must not be the category or one of its descendants. May
 *       be {@code null}.
 */
public record MoveCategoryRequest(
        UUID parentId,
        @Min(0) @Max(9999) Integer sortOrder
) {
}
