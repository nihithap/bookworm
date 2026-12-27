package com.bookworm.api.model;

import jakarta.validation.constraints.NotNull;

import java.time.Instant;

/**
 * @param description May be {@code null}.
 * @param location May be {@code null}.
 */
public record TrackingEvent(
        @NotNull String status,
        String description,
        String location,
        @NotNull Instant occurredAt
) {
}
