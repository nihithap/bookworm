package com.bookworm.api.model;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * @param code Case-insensitive.
 */
public record ApplyCouponRequest(
        @NotNull @Size(min = 4, max = 40) @Pattern(regexp = "^[A-Za-z0-9_-]+$") String code
) {
}
