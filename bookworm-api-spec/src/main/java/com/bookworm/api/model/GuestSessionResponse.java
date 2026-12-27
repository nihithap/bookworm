package com.bookworm.api.model;

import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.UUID;

/**
 * @param guestToken Send as `X-Guest-Token`.
 */
public record GuestSessionResponse(
        @NotNull UUID guestSessionId,
        @NotNull String guestToken,
        @NotNull Instant expiresAt
) {

    /** Secrets are masked so they never reach logs. */
    @Override
    public String toString() {
        return "GuestSessionResponse[" + "guestSessionId=" + guestSessionId + ", " + "guestToken=" + "***" + ", " + "expiresAt=" + expiresAt + "]";
    }
}
