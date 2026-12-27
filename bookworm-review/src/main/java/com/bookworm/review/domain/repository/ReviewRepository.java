package com.bookworm.review.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.review.domain.model.Review;
import com.bookworm.review.domain.model.ReviewStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code review.review}. */
public interface ReviewRepository extends BaseRepository<Review> {

    /** Unique lookup, index {@code uq_review_book_member}. */
    Optional<Review> findByBookIdAndMemberId(UUID bookId, UUID memberId);

    /** Unique lookup, index {@code uq_review_book_member}. */
    boolean existsByBookIdAndMemberId(UUID bookId, UUID memberId);

    /** Index {@code ix_review_book}. */
    Page<Review> findByBookIdAndStatus(UUID bookId, ReviewStatus status, Pageable pageable);

    /** Index {@code ix_review_book}. */
    List<Review> findByBookIdAndStatus(UUID bookId, ReviewStatus status);

    /** Index {@code ix_review_member}. */
    Page<Review> findByMemberId(UUID memberId, Pageable pageable);

    /** Index {@code ix_review_member}. */
    List<Review> findByMemberId(UUID memberId);

    /** Index {@code ix_review_moderation_queue}. */
    Page<Review> findByCreatedAtBefore(Instant createdAt, Pageable pageable);

    /** Index {@code ix_review_moderation_queue}. */
    List<Review> findByCreatedAtBefore(Instant createdAt);

    /** Index {@code ix_review_order_id}. */
    Page<Review> findByOrderId(UUID orderId, Pageable pageable);

    /** Index {@code ix_review_order_id}. */
    List<Review> findByOrderId(UUID orderId);
}
