package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.time.LocalDate;
import java.util.UUID;

/**
 * @param pageCount May be {@code null}.
 * @param weightGrams May be {@code null}.
 * @param publicationDate May be {@code null}.
 * @param currentPrice Monetary amount.
 * @param deliveryEstimate May be {@code null}.
 */
public record EditionResponse(
        @NotNull UUID id,
        @NotNull UUID bookId,
        @NotNull BookFormat format,
        @NotNull String language,
        @NotNull @Pattern(regexp = "^[0-9]{13}$") String isbn13,
        Integer pageCount,
        Integer weightGrams,
        LocalDate publicationDate,
        @NotNull AvailabilityStatus availabilityStatus,
        @NotNull @Valid Money currentPrice,
        @Valid DeliveryEstimate deliveryEstimate,
        @NotNull Integer version
) {
}
