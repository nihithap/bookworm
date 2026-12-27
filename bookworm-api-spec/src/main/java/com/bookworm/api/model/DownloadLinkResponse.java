package com.bookworm.api.model;

import jakarta.validation.constraints.NotNull;

import java.time.Instant;

/**
 * @param url Signed, single-use link valid for 5 minutes.
 * @param downloadsRemaining Null means unlimited. May be {@code null}.
 */
public record DownloadLinkResponse(
        @NotNull String url,
        @NotNull Instant expiresAt,
        Integer downloadsRemaining
) {
}
