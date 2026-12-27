package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.util.List;

/**
 * @param pincode 6-digit postal code. Must exist in the postal-area reference data.
 * @param totalWeightGrams Sum of weight x quantity of the physical items. eBooks are ignored.
 */
public record RateQuoteResponse(
        @NotNull @Pattern(regexp = "^[0-9]{6}$") String pincode,
        @NotNull @Min(0) Integer totalWeightGrams,
        @NotNull List<@Valid RateQuoteOption> options
) {
    public RateQuoteResponse {
        options = options == null ? java.util.Collections.emptyList() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(options));
    }
}
