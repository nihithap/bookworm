package com.bookworm.api.model;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Audit fields returned on administration resources.
 * @param currency ISO 4217 currency code.
 * @param validTo May be {@code null}.
 * @param createdBy May be {@code null}.
 * @param updatedBy May be {@code null}.
 */
public record RateCardResponse(
        @NotNull UUID id,
        @NotNull UUID storeId,
        @NotNull String name,
        @NotNull @Pattern(regexp = "^[A-Z]{3}$") String currency,
        @NotNull LocalDate validFrom,
        LocalDate validTo,
        @NotNull ActiveStatus status,
        @NotNull @Min(0) Integer ruleCount,
        Instant createdAt,
        UUID createdBy,
        Instant updatedAt,
        UUID updatedBy,
        @Min(0) Integer version
) {
}
