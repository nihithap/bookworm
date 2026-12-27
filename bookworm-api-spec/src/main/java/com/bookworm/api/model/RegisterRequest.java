package com.bookworm.api.model;

import com.fasterxml.jackson.annotation.JsonProperty;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/**
 * @param email Stored lower-case. Unique among active members.
 * @param password 10-72 characters with at least one upper-case letter, one lower-case letter, one digit and
 *       one symbol. Must not contain the e-mail local part.
 * @param firstName Letters, spaces, apostrophe, hyphen and period.
 * @param lastName Letters, spaces, apostrophe, hyphen and period.
 * @param phone E.164 phone number.
 * @param preferredLanguage Language code that exists in the language reference data, for example `en`.
 * @param guestSessionId Active, unexpired guest session whose cart is carried over.
 * @param acceptTerms Must be `true`.
 */
public record RegisterRequest(
        @NotNull @Size(max = 254) @Email String email,
        @JsonProperty(access = JsonProperty.Access.WRITE_ONLY) @NotNull @Size(min = 10, max = 72) @Pattern(regexp = "^(?=.*[a-z])(?=.*[A-Z])(?=.*[0-9])(?=.*[^A-Za-z0-9]).{10,72}$") String password,
        @NotNull @Size(min = 1, max = 80) String firstName,
        @Size(max = 80) String lastName,
        @Pattern(regexp = "^\\+[1-9][0-9]{7,14}$") String phone,
        @Pattern(regexp = "^[a-z]{2,3}$") String preferredLanguage,
        UUID guestSessionId,
        @NotNull Boolean acceptTerms
) {

    /** Secrets are masked so they never reach logs. */
    @Override
    public String toString() {
        return "RegisterRequest[" + "email=" + email + ", " + "password=" + "***" + ", " + "firstName=" + firstName + ", " + "lastName=" + lastName + ", " + "phone=" + phone + ", " + "preferredLanguage=" + preferredLanguage + ", " + "guestSessionId=" + guestSessionId + ", " + "acceptTerms=" + acceptTerms + "]";
    }
}
