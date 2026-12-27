package com.bookworm.api.model;

import com.fasterxml.jackson.annotation.JsonProperty;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * @param newPassword 10-72 characters with at least one upper-case letter, one lower-case letter, one digit
 *       and one symbol. Must not contain the e-mail local part.
 */
public record PasswordResetConfirmRequest(
        @NotNull @Size(min = 1, max = 128) String token,
        @JsonProperty(access = JsonProperty.Access.WRITE_ONLY) @NotNull @Size(min = 10, max = 72) @Pattern(regexp = "^(?=.*[a-z])(?=.*[A-Z])(?=.*[0-9])(?=.*[^A-Za-z0-9]).{10,72}$") String newPassword
) {

    /** Secrets are masked so they never reach logs. */
    @Override
    public String toString() {
        return "PasswordResetConfirmRequest[" + "token=" + "***" + ", " + "newPassword=" + "***" + "]";
    }
}
