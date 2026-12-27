package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

/**
 * @param balance Monetary amount.
 * @param held Monetary amount.
 * @param available Monetary amount.
 */
public record WalletResponse(
        @NotNull UUID id,
        @NotNull @Valid Money balance,
        @NotNull @Valid Money held,
        @NotNull @Valid Money available,
        @NotNull Status status
) {

    public enum Status {
        ACTIVE,
        FROZEN
    }
}
