package com.bookworm.review.domain.repository;

import com.bookworm.common.persistence.AppendOnlyRepository;
import com.bookworm.review.domain.model.ReviewModeration;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.UUID;

/** Append-only (insert and read) persistence for {@code review.review_moderation}. */
public interface ReviewModerationRepository extends AppendOnlyRepository<ReviewModeration> {

    /** Index {@code ix_review_moderation_review}. */
    Page<ReviewModeration> findByReviewId(UUID reviewId, Pageable pageable);
}
