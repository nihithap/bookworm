package com.bookworm.api.model;

import jakarta.validation.constraints.NotNull;

import java.time.Instant;

/**
 * @param location May be {@code null}.
 */
public record ReturnTrackingEvent(
        @NotNull String status,
        String location,
        @NotNull Instant occurredAt
) {
}
