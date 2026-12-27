package com.bookworm.api.model;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** Values for the header cart badge. */
public record CartSummaryResponse(
        @NotNull @Min(0) Integer totalQuantity,
        @NotNull @Min(0) @Max(50) Integer lineCount
) {
}
