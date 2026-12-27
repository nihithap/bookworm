package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;

/**
 * @param accessToken Short-lived JWT.
 * @param expiresIn Access-token lifetime in seconds.
 * @param cartMerged True when a guest cart was merged during login.
 */
public record TokenResponse(
        @NotNull String accessToken,
        @NotNull TokenType tokenType,
        @NotNull Integer expiresIn,
        @NotNull String refreshToken,
        @NotNull Instant refreshExpiresAt,
        @NotNull @Valid MemberSummary member,
        Boolean cartMerged
) {

    /** Secrets are masked so they never reach logs. */
    @Override
    public String toString() {
        return "TokenResponse[" + "accessToken=" + "***" + ", " + "tokenType=" + "***" + ", " + "expiresIn=" + expiresIn + ", " + "refreshToken=" + "***" + ", " + "refreshExpiresAt=" + refreshExpiresAt + ", " + "member=" + member + ", " + "cartMerged=" + cartMerged + "]";
    }

    public enum TokenType {
        Bearer
    }
}
