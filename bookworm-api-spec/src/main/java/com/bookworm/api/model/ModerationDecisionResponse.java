package com.bookworm.api.model;

import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.UUID;

/**
 * @param decision A removal is stored as `REJECTED` with its reason.
 * @param reason May be {@code null}.
 */
public record ModerationDecisionResponse(
        @NotNull UUID id,
        @NotNull Decision decision,
        String reason,
        @NotNull UUID moderatorId,
        @NotNull Instant decidedAt
) {

    /** A removal is stored as `REJECTED` with its reason. */
    public enum Decision {
        APPROVED,
        REJECTED
    }
}
