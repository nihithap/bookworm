package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.UUID;

/**
 * @param amount Monetary amount.
 * @param referenceId May be {@code null}.
 */
public record WalletTransactionResponse(
        @NotNull UUID id,
        @NotNull Type type,
        @NotNull @Valid Money amount,
        ReferenceType referenceType,
        UUID referenceId,
        @NotNull Instant createdAt
) {

    public enum Type {
        CREDIT,
        DEBIT,
        HOLD,
        RELEASE
    }

    public enum ReferenceType {
        ORDER,
        REFUND,
        TOPUP,
        ADJUSTMENT
    }
}
