package com.bookworm.api.model;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record RefreshRequest(
        @NotNull @Size(min = 1, max = 512) String refreshToken
) {

    /** Secrets are masked so they never reach logs. */
    @Override
    public String toString() {
        return "RefreshRequest[" + "refreshToken=" + "***" + "]";
    }
}
