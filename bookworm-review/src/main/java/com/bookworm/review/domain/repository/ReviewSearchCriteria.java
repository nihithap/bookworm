package com.bookworm.review.domain.repository;

import com.bookworm.review.domain.model.ReviewStatus;
import lombok.Builder;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/**
 * Filters for listing reviews (storefront book page, member's own reviews, moderation queue).
 * Every field is optional.
 *
 * @param bookId      reviews of this book
 * @param memberId    reviews written by this member
 * @param statuses    review is in any of these statuses; storefront callers pass {@code PUBLISHED}
 * @param minRating   rating is at least this value (inclusive)
 * @param maxRating   rating is at most this value (inclusive)
 * @param createdFrom created at or after this instant
 * @param createdTo   created before this instant (exclusive)
 * @param text        title or body contains this text (case-insensitive)
 */
@Builder(toBuilder = true)
public record ReviewSearchCriteria(
        UUID bookId,
        UUID memberId,
        Set<ReviewStatus> statuses,
        Short minRating,
        Short maxRating,
        Instant createdFrom,
        Instant createdTo,
        String text) {

    public ReviewSearchCriteria {
        if (minRating != null && maxRating != null && minRating > maxRating) {
            throw new IllegalArgumentException("minRating must not exceed maxRating");
        }
        if (createdFrom != null && createdTo != null && createdFrom.isAfter(createdTo)) {
            throw new IllegalArgumentException("createdFrom must not be after createdTo");
        }
    }
}
