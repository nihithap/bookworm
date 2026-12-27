package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

/**
 * Exactly one of `pincode` or `addressId` is required.
 * @param pincode 6-digit postal code. Must exist in the postal-area reference data.
 * @param addressId Member's own address. Members only.
 * @param items No duplicate `editionId`.
 */
public record RateQuoteRequest(
        @Pattern(regexp = "^[0-9]{6}$") String pincode,
        UUID addressId,
        @NotNull @Size(min = 1, max = 50) List<@NotNull @Valid RateQuoteItem> items
) {
    public RateQuoteRequest {
        items = items == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(items));
    }
}
