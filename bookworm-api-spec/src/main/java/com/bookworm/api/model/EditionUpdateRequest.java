package com.bookworm.api.model;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;

import java.time.LocalDate;

public record EditionUpdateRequest(
        @Pattern(regexp = "^[a-z]{2,3}$") String languageCode,
        @Min(1) @Max(20000) Integer pageCount,
        @Min(1) @Max(50000) Integer weightGrams,
        LocalDate publicationDate
) {
}
