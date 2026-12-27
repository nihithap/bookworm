package com.bookworm.api.model;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.time.Instant;
import java.util.UUID;

/**
 * @param websiteUrl May be {@code null}.
 * @param contactEmail Returned to administration callers only. May be {@code null}.
 * @param description May be {@code null}.
 */
public record PublisherResponse(
        @NotNull UUID id,
        @NotNull String name,
        @NotNull @Pattern(regexp = "^[a-z0-9]+(-[a-z0-9]+)*$") String slug,
        String websiteUrl,
        @Email String contactEmail,
        String description,
        Integer bookCount,
        @NotNull Integer version,
        Instant createdAt,
        Instant updatedAt
) {
}
