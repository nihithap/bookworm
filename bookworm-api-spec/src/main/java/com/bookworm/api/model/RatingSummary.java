package com.bookworm.api.model;

import com.fasterxml.jackson.annotation.JsonProperty;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

/**
 * @param histogram Number of ratings per star.
 */
public record RatingSummary(
        @NotNull @DecimalMin("0") @DecimalMax("5") BigDecimal average,
        @NotNull @Min(0) Integer count,
        @NotNull @Valid Histogram histogram
) {

    /** Number of ratings per star. */
    public record Histogram(
            @JsonProperty("1") @Min(0) Integer n1,
            @JsonProperty("2") @Min(0) Integer n2,
            @JsonProperty("3") @Min(0) Integer n3,
            @JsonProperty("4") @Min(0) Integer n4,
            @JsonProperty("5") @Min(0) Integer n5
    ) {
    }
}
