package com.bookworm.api.model;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * @param code Unique.
 */
public record ShippingZoneRequest(
        @NotNull @Size(min = 2, max = 30) @Pattern(regexp = "^[A-Z0-9_]+$") String code,
        @NotNull @Size(min = 1, max = 100) String name
) {
}
