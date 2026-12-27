package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/**
 * @param amount Monetary amount that must be greater than zero.
 */
public record WalletAdjustmentRequest(
        @NotNull UUID memberId,
        @NotNull Type type,
        @NotNull @Valid PositiveMoney amount,
        @NotNull @Size(min = 3, max = 300) String reason
) {

    public enum Type {
        CREDIT,
        DEBIT
    }
}
