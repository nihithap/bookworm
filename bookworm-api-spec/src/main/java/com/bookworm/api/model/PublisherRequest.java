package com.bookworm.api.model;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * @param name Unique, case-insensitive, among active publishers.
 * @param websiteUrl Absolute https URL.
 */
public record PublisherRequest(
        @NotNull @Size(min = 1, max = 200) String name,
        @Size(max = 220) @Pattern(regexp = "^[a-z0-9]+(-[a-z0-9]+)*$") String slug,
        @Size(max = 300) @Pattern(regexp = "(?s)^https://.*") String websiteUrl,
        @Size(max = 254) @Email String contactEmail,
        @Size(max = 5000) String description
) {
}
