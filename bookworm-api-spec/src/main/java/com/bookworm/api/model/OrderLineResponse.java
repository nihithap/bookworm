package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.util.UUID;

/**
 * @param title Snapshot taken at order time.
 * @param unitPrice Monetary amount.
 * @param tax Monetary amount.
 * @param lineTotal Monetary amount.
 */
public record OrderLineResponse(
        @NotNull UUID id,
        @NotNull @Min(1) Integer lineNumber,
        @NotNull UUID editionId,
        @NotNull UUID bookId,
        @NotNull String title,
        @Pattern(regexp = "^[0-9]{13}$") String isbn13,
        @NotNull FulfilmentType fulfilmentType,
        @NotNull @Min(1) Integer quantity,
        @NotNull @Valid Money unitPrice,
        @NotNull @Valid Money tax,
        @NotNull @Valid Money lineTotal
) {
}
