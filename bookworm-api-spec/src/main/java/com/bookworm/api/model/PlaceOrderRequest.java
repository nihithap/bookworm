package com.bookworm.api.model;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * @param acceptTerms Must be `true`.
 */
public record PlaceOrderRequest(
        @NotNull Boolean acceptTerms,
        @Size(max = 500) String notes
) {
}
