package com.bookworm.identity.application.port;

import java.time.Instant;
import java.util.Collection;
import java.util.UUID;

/** Creates signed access tokens. */
public interface AccessTokenIssuer {

    record IssuedToken(String value, Instant expiresAt) {
    }

    IssuedToken issue(UUID memberId, Collection<String> roles);
}
