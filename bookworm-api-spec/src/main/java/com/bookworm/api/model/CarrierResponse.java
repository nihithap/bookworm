package com.bookworm.api.model;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.UUID;

/**
 * Audit fields returned on administration resources.
 * @param trackingUrlTemplate May be {@code null}.
 * @param createdBy May be {@code null}.
 * @param updatedBy May be {@code null}.
 */
public record CarrierResponse(
        @NotNull UUID id,
        @NotNull String code,
        @NotNull String name,
        String trackingUrlTemplate,
        @NotNull ActiveStatus status,
        Instant createdAt,
        UUID createdBy,
        Instant updatedAt,
        UUID updatedBy,
        @Min(0) Integer version
) {
}
