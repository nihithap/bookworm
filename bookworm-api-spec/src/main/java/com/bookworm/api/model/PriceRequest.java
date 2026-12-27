package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;

/**
 * @param price Amount between 0.00 and 9999999.99. Currency must be active.
 * @param effectiveFrom Defaults to now. Must be later than the current price start and must not overlap.
 */
public record PriceRequest(
        @NotNull @Valid Money price,
        Instant effectiveFrom
) {
}
