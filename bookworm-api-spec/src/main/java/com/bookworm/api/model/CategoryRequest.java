package com.bookworm.api.model;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/**
 * @param name Unique among siblings (case-insensitive).
 * @param slug Generated from `name` when absent. Globally unique.
 * @param parentId Null means root. Must not be the category itself. Maximum tree depth is 3. May be {@code
 *       null}.
 */
public record CategoryRequest(
        @NotNull @Size(min = 1, max = 100) String name,
        @Size(max = 120) @Pattern(regexp = "^[a-z0-9]+(-[a-z0-9]+)*$") String slug,
        UUID parentId,
        @Min(0) @Max(9999) Integer sortOrder
) {
    public CategoryRequest {
        sortOrder = sortOrder == null ? 0 : sortOrder;
    }
}
