package com.bookworm.api.model;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * @param slug Generated from `displayName` when absent. Unique among active authors.
 * @param photoUrl Absolute https URL.
 */
public record AuthorRequest(
        @NotNull @Size(min = 1, max = 200) String displayName,
        @Size(max = 220) @Pattern(regexp = "^[a-z0-9]+(-[a-z0-9]+)*$") String slug,
        @Size(max = 10000) String biography,
        @Size(max = 500) @Pattern(regexp = "(?s)^https://.*") String photoUrl
) {
}
