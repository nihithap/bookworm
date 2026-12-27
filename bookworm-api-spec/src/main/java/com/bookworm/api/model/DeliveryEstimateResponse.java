package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

/**
 * @param methodCode Null for digital editions. May be {@code null}.
 */
public record DeliveryEstimateResponse(
        @NotNull UUID editionId,
        @NotNull @Valid DeliveryEstimate estimate,
        String methodCode
) {
}
