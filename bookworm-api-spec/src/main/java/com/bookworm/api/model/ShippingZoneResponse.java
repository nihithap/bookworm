package com.bookworm.api.model;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Audit fields returned on administration resources.
 * @param pincodes Returned by update and postal-area replacement only.
 * @param createdBy May be {@code null}.
 * @param updatedBy May be {@code null}.
 */
public record ShippingZoneResponse(
        @NotNull UUID id,
        @NotNull String code,
        @NotNull String name,
        @NotNull @Min(0) Integer postalAreaCount,
        List<@Pattern(regexp = "^[0-9]{6}$") String> pincodes,
        Instant createdAt,
        UUID createdBy,
        Instant updatedAt,
        UUID updatedBy,
        @Min(0) Integer version
) {
    public ShippingZoneResponse {
        pincodes = pincodes == null ? java.util.Collections.emptyList() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(pincodes));
    }
}
