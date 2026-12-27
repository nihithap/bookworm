package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.UUID;

/**
 * @param price Monetary amount.
 * @param validTo Null means current price. May be {@code null}.
 */
public record PriceResponse(
        @NotNull UUID id,
        @NotNull @Valid Money price,
        @NotNull Instant validFrom,
        Instant validTo
) {
}
