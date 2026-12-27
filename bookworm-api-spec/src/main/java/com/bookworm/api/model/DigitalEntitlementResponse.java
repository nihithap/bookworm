package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.UUID;

/**
 * @param book Compact book reference used inside carts, digital entitlements and moderation items.
 * @param expiresAt May be {@code null}.
 * @param maxDownloads Null means unlimited. May be {@code null}.
 */
public record DigitalEntitlementResponse(
        @NotNull UUID id,
        @NotNull UUID orderId,
        @NotNull @Valid BookMini book,
        @NotNull UUID editionId,
        @NotNull EntitlementStatus status,
        @NotNull Instant grantedAt,
        Instant expiresAt,
        @NotNull @Min(0) Integer downloadsUsed,
        Integer maxDownloads,
        @NotNull Integer version
) {
}
