package com.bookworm.api.model;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.Set;

/**
 * @param pincodes Replaces the zone's whole set. Every pincode must exist in the postal-area reference data
 *       and belong to no other zone.
 */
public record ZonePostalAreasRequest(
        @NotNull @Size(min = 0, max = 20000) Set<@NotNull @Pattern(regexp = "^[0-9]{6}$") String> pincodes
) {
    public ZonePostalAreasRequest {
        pincodes = pincodes == null ? null : java.util.Collections.unmodifiableSet(new java.util.LinkedHashSet<>(pincodes));
    }
}
