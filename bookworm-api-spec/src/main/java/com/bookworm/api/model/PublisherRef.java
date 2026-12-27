package com.bookworm.api.model;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.util.UUID;

public record PublisherRef(
        @NotNull UUID id,
        @NotNull String name,
        @NotNull @Pattern(regexp = "^[a-z0-9]+(-[a-z0-9]+)*$") String slug
) {
}
