package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

/**
 * @param currency ISO 4217 currency code.
 * @param subtotal Sum of line totals at snapshot prices.
 * @param version Informational. Cart item operations do not use `If-Match`.
 */
public record CartResponse(
        @NotNull UUID id,
        @NotNull Status status,
        @NotNull @Pattern(regexp = "^[A-Z]{3}$") String currency,
        @NotNull @Size(min = 0, max = 50) List<@Valid CartItemResponse> items,
        @NotNull @Valid Money subtotal,
        @NotNull @Min(0) Integer totalQuantity,
        @NotNull @Min(0) @Max(50) Integer lineCount,
        @NotNull Boolean hasUnavailableItems,
        @NotNull Boolean hasPriceChanges,
        @NotNull Integer version
) {
    public CartResponse {
        items = items == null ? java.util.Collections.emptyList() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(items));
    }

    public enum Status {
        ACTIVE,
        LOCKED,
        CONVERTED,
        ABANDONED
    }
}
