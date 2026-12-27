package com.bookworm.api.model;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/**
 * @param currencyCode ISO 4217 currency code.
 * @param validFrom Unique per store among active cards.
 * @param validTo Not earlier than `validFrom`. Absent means open-ended.
 */
public record RateCardRequest(
        @NotNull @Size(min = 1, max = 100) String name,
        @NotNull @Pattern(regexp = "^[A-Z]{3}$") String currencyCode,
        @NotNull LocalDate validFrom,
        LocalDate validTo,
        ActiveStatus status
) {
    public RateCardRequest {
        status = status == null ? ActiveStatus.ACTIVE : status;
    }
}
