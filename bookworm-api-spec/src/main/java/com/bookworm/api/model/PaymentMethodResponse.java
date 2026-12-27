package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/**
 * @param disabledReason May be {@code null}.
 * @param walletBalance Present for `WALLET`.
 */
public record PaymentMethodResponse(
        @NotNull PaymentMethod method,
        @NotNull Boolean enabled,
        String disabledReason,
        @Valid Money walletBalance
) {
}
