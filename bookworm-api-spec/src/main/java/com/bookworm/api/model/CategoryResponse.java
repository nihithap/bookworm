package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.util.List;
import java.util.UUID;

/**
 * @param parentId May be {@code null}.
 * @param bookCount Present when `includeCounts=true`.
 * @param children Only for `view=TREE`.
 */
public record CategoryResponse(
        @NotNull UUID id,
        @NotNull String name,
        @NotNull @Pattern(regexp = "^[a-z0-9]+(-[a-z0-9]+)*$") String slug,
        UUID parentId,
        Integer sortOrder,
        Integer bookCount,
        List<@Valid CategoryResponse> children,
        @NotNull Integer version
) {
    public CategoryResponse {
        children = children == null ? java.util.Collections.emptyList() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(children));
    }
}
