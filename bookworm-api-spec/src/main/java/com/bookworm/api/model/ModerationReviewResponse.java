package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.UUID;

/**
 * @param title May be {@code null}.
 * @param status Included only for the owner and moderators.
 * @param rejectionReason Owner only, when REJECTED or REMOVED. May be {@code null}.
 * @param previousDecisions Count of earlier decisions.
 */
public record ModerationReviewResponse(
        @NotNull UUID id,
        @NotNull UUID bookId,
        @NotNull @Min(1) @Max(5) Integer rating,
        String title,
        @NotNull String body,
        @NotNull Boolean verifiedPurchase,
        @NotNull @Valid Reviewer reviewer,
        ReviewStatus status,
        String rejectionReason,
        @NotNull Instant createdAt,
        @NotNull Instant updatedAt,
        @NotNull Integer version,
        @NotNull UUID memberId,
        @NotNull @Valid Book book,
        @NotNull Instant submittedAt,
        @NotNull @Min(0) Integer previousDecisions
) {

    /**
     * @param displayName First name plus last initial.
     */
    public record Reviewer(
            @NotNull String displayName
    ) {
    }

    public record Book(
            @NotNull UUID id,
            @NotNull String title
    ) {
    }
}
