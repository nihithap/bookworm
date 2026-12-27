package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.time.LocalDate;

/**
 * @param formatCode Cannot be changed later.
 * @param languageCode Must exist in the language reference data.
 * @param isbn13 Valid ISBN-13 check digit. Unique among active editions. Cannot be changed later.
 * @param weightGrams Required for physical formats. Must be null for `EBOOK`.
 * @param initialPrice Amount must be greater than 0. Becomes the current price.
 */
public record EditionCreateRequest(
        @NotNull BookFormat formatCode,
        @NotNull @Pattern(regexp = "^[a-z]{2,3}$") String languageCode,
        @NotNull @Pattern(regexp = "^[0-9]{13}$") String isbn13,
        @Min(1) @Max(20000) Integer pageCount,
        @Min(1) @Max(50000) Integer weightGrams,
        LocalDate publicationDate,
        AvailabilityStatus availabilityStatus,
        @NotNull @Valid Money initialPrice
) {
    public EditionCreateRequest {
        availabilityStatus = availabilityStatus == null ? AvailabilityStatus.IN_STOCK : availabilityStatus;
    }
}
