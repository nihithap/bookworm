package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

/**
 * @param amount Monetary amount.
 */
public record OrderPaymentRef(
        @NotNull UUID id,
        @NotNull PaymentMethod method,
        @NotNull PaymentStatus status,
        @NotNull @Valid Money amount
) {
}
