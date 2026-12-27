package com.bookworm.api.model;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

/**
 * @param digital True means instant delivery (eBook).
 */
public record DeliveryEstimate(
        @NotNull LocalDate from,
        @NotNull LocalDate to,
        @NotNull Boolean digital
) {
}
