package com.bookworm.identity.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings of the authentication service ({@code bookworm.auth.*}).
 *
 * @param jwtSecret     HMAC key for access tokens, at least 32 bytes. No default: set it from the environment.
 * @param logTokens     development only: write one-time tokens to the log so a developer can complete e-mail
 *                      verification without a mail system. Must stay false in production.
 */
@ConfigurationProperties(prefix = "bookworm.auth")
public record AuthProperties(
        String jwtSecret,
        @DefaultValue("bookworm") String issuer,
        @DefaultValue("15m") Duration accessTokenTtl,
        @DefaultValue("30d") Duration refreshTokenTtl,
        @DefaultValue("30d") Duration guestSessionTtl,
        @DefaultValue("24h") Duration verificationTokenTtl,
        @DefaultValue("1h") Duration passwordResetTokenTtl,
        @DefaultValue("5") int maxFailedAttempts,
        @DefaultValue("15m") Duration lockDuration,
        @DefaultValue("false") boolean logTokens) {
}
