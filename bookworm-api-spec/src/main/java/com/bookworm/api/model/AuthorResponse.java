package com.bookworm.api.model;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.time.Instant;
import java.util.UUID;

/**
 * @param biography May be {@code null}.
 * @param photoUrl May be {@code null}.
 * @param followedByMe Null for guests. May be {@code null}.
 */
public record AuthorResponse(
        @NotNull UUID id,
        @NotNull String displayName,
        @NotNull @Pattern(regexp = "^[a-z0-9]+(-[a-z0-9]+)*$") String slug,
        String biography,
        String photoUrl,
        Integer bookCount,
        Integer followerCount,
        Boolean followedByMe,
        @NotNull Integer version,
        Instant createdAt,
        Instant updatedAt
) {
}
