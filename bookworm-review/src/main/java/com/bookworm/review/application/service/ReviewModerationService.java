package com.bookworm.review.application.service;

import com.bookworm.api.model.ApproveReviewRequest;
import com.bookworm.api.model.ModerationDecisionResponse;
import com.bookworm.api.model.PageOfModerationReviewResponse;
import com.bookworm.api.model.RejectReviewRequest;
import com.bookworm.api.model.ReviewResponse;
import com.bookworm.common.error.DomainException;
import com.bookworm.common.error.ErrorCode;
import com.bookworm.common.persistence.Specs;
import com.bookworm.common.persistence.Versions;
import com.bookworm.common.security.CallerPrincipal;
import com.bookworm.review.domain.model.ModerationDecision;
import com.bookworm.review.domain.model.Review;
import com.bookworm.review.domain.model.ReviewModeration;
import com.bookworm.review.domain.model.ReviewStatus;
import com.bookworm.review.domain.repository.ReviewModerationRepository;
import com.bookworm.review.domain.repository.ReviewRepository;
import com.bookworm.review.domain.repository.ReviewSearchCriteria;
import com.bookworm.review.domain.repository.ReviewSearchRepository;
import com.bookworm.review.web.mapper.ReviewModerationMapper;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Moderation of reviews (RV8 to RV12). The role check is done by the web layer. Every decision adds a row to the
 * append-only moderation log. The schema knows the decisions APPROVED and REJECTED only, so a removal (RV11) is
 * logged as REJECTED.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class ReviewModerationService {

    private final ReviewRepository reviews;
    private final ReviewModerationRepository moderations;
    private final ReviewSearchRepository search;
    private final ReviewModerationMapper moderationMapper;
    private final ReviewAssembler assembler;

    /** RV8. Oldest first; PENDING_MODERATION unless another status is asked for. */
    @Transactional(readOnly = true)
    public PageOfModerationReviewResponse queue(ReviewStatus status, UUID bookId, Instant from, Instant to,
                                                int page, int size) {
        if (from != null && to != null && from.isAfter(to)) {
            throw DomainException.of(ErrorCode.VALIDATION_FAILED, "from must not be after to");
        }
        ReviewSearchCriteria criteria = ReviewSearchCriteria.builder()
                .statuses(Set.of(status == null ? ReviewStatus.PENDING_MODERATION : status))
                .bookId(bookId).createdFrom(from).createdTo(to).build();
        Page<Review> found = search.search(criteria, PageRequest.of(Math.max(page, 0),
                Math.min(Math.max(size, 1), 100), Sort.by("createdAt").and(Sort.by("id"))));
        return new PageOfModerationReviewResponse(found.getNumber(), found.getSize(), found.getTotalElements(),
                found.getTotalPages(), assembler.moderationResponses(found.getContent()));
    }

    /** RV9. PENDING_MODERATION to PUBLISHED. */
    public ReviewResponse approve(CallerPrincipal caller, UUID reviewId, Long expectedVersion, ApproveReviewRequest request) {
        return decide(caller, reviewId, expectedVersion, ReviewStatus.PENDING_MODERATION, ReviewStatus.PUBLISHED,
                ModerationDecision.APPROVED, request == null ? null : request.note());
    }

    /** RV10. PENDING_MODERATION to REJECTED. */
    public ReviewResponse reject(CallerPrincipal caller, UUID reviewId, Long expectedVersion, RejectReviewRequest request) {
        return decide(caller, reviewId, expectedVersion, ReviewStatus.PENDING_MODERATION, ReviewStatus.REJECTED,
                ModerationDecision.REJECTED, request.reason());
    }

    /** RV11. PUBLISHED to REMOVED. */
    public ReviewResponse remove(CallerPrincipal caller, UUID reviewId, Long expectedVersion, RejectReviewRequest request) {
        return decide(caller, reviewId, expectedVersion, ReviewStatus.PUBLISHED, ReviewStatus.REMOVED,
                ModerationDecision.REJECTED, request.reason());
    }

    /** RV12. Decisions of a review, oldest first. */
    @Transactional(readOnly = true)
    public List<ModerationDecisionResponse> history(UUID reviewId) {
        Review review = load(reviewId);
        return moderationMapper.toModerationDecisionResponseList(
                moderations.findAll(Specs.<ReviewModeration>eq("review.id", review.getId()),
                        Sort.by("createdAt").and(Sort.by("id"))));
    }

    private ReviewResponse decide(CallerPrincipal caller, UUID reviewId, Long expectedVersion, ReviewStatus required,
                                  ReviewStatus target, ModerationDecision decision, String reason) {
        Review review = load(reviewId);
        if (review.getStatus() != required) {
            throw DomainException.of(ErrorCode.REVIEW_INVALID_STATE,
                    "The review is " + review.getStatus() + ", expected " + required);
        }
        Versions.check(review, expectedVersion);
        review.setStatus(target);
        review = reviews.saveAndFlush(review);
        ReviewModeration entry = new ReviewModeration();
        entry.setReview(review);
        entry.setDecision(decision);
        entry.setReason(reason == null || reason.isBlank() ? null : reason.trim());
        moderations.save(entry);
        log.info("Review {} moved to {} by {}; the author is not notified (no notification module)", reviewId, target,
                caller.logId());
        return assembler.responses(List.of(review), caller, true).get(0);
    }

    private Review load(UUID reviewId) {
        return reviews.findById(reviewId).orElseThrow(() -> DomainException.notFound("Review"));
    }
}
