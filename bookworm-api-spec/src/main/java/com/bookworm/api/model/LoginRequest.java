package com.bookworm.api.model;

import com.fasterxml.jackson.annotation.JsonProperty;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/**
 * @param guestSessionId When given, the guest cart is merged into the member cart.
 */
public record LoginRequest(
        @NotNull @Size(max = 254) @Email String email,
        @JsonProperty(access = JsonProperty.Access.WRITE_ONLY) @NotNull @Size(min = 1, max = 72) String password,
        UUID guestSessionId
) {

    /** Secrets are masked so they never reach logs. */
    @Override
    public String toString() {
        return "LoginRequest[" + "email=" + email + ", " + "password=" + "***" + ", " + "guestSessionId=" + guestSessionId + "]";
    }
}
