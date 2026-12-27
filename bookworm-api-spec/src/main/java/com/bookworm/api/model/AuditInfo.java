package com.bookworm.api.model;

import jakarta.validation.constraints.Min;

import java.time.Instant;
import java.util.UUID;

/**
 * Audit fields returned on administration resources.
 * @param createdBy May be {@code null}.
 * @param updatedBy May be {@code null}.
 */
public record AuditInfo(
        Instant createdAt,
        UUID createdBy,
        Instant updatedAt,
        UUID updatedBy,
        @Min(0) Integer version
) {
}
