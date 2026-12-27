package com.bookworm.api.model;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record VerifyEmailRequest(
        @NotNull @Size(min = 1, max = 128) String token
) {

    /** Secrets are masked so they never reach logs. */
    @Override
    public String toString() {
        return "VerifyEmailRequest[" + "token=" + "***" + "]";
    }
}
