package com.bookworm.review.application.service;

import com.bookworm.api.model.CreateReviewRequest;
import com.bookworm.api.model.PageOfReviewResponse;
import com.bookworm.api.model.RatingSummary;
import com.bookworm.api.model.ReviewPage;
import com.bookworm.api.model.ReviewResponse;
import com.bookworm.api.model.UpdateReviewRequest;
import com.bookworm.common.error.DomainException;
import com.bookworm.common.error.ErrorCode;
import com.bookworm.common.persistence.SortParser;
import com.bookworm.common.persistence.Specs;
import com.bookworm.common.persistence.Versions;
import com.bookworm.common.security.CallerPrincipal;
import com.bookworm.contracts.port.CatalogQueryPort;
import com.bookworm.contracts.port.EngagementPorts.RatingQueryPort;
import com.bookworm.contracts.port.EngagementPorts.RatingView;
import com.bookworm.contracts.port.OrderingPorts.PurchaseVerificationPort;
import com.bookworm.review.domain.model.Review;
import com.bookworm.review.domain.model.ReviewStatus;
import com.bookworm.review.domain.repository.ReviewRepository;
import com.bookworm.review.web.mapper.ReviewMapper;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Storefront reviews (RV1 to RV7). A new or edited review waits for moderation; only PUBLISHED reviews are public
 * and count in the rating summary.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class ReviewService {

    private static final int MIN_BODY_LENGTH = 10;
    private static final Map<String, String> BOOK_SORTS = Map.of("createdAt", "createdAt", "rating", "rating");
    private static final Map<String, String> MY_SORTS = Map.of("createdAt", "createdAt");
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by("id"));

    private final ReviewRepository reviews;
    private final ReviewMapper mapper;
    private final ReviewAssembler assembler;
    private final CatalogQueryPort catalog;
    private final PurchaseVerificationPort purchases;
    private final RatingQueryPort ratings;

    /** RV1. PUBLISHED reviews of a visible book, plus the signed-in member's own review whatever its status. */
    @Transactional(readOnly = true)
    public ReviewPage listBookReviews(CallerPrincipal caller, UUID bookId, Set<Integer> ratingFilter,
                                      boolean verifiedOnly, String sort, int page, int size) {
        requireVisibleBook(bookId);
        Set<Short> wanted = ratingFilter == null ? Set.of() : ratingFilter.stream().map(ReviewService::rating)
                .collect(Collectors.toSet());
        Specification<Review> spec = Specs.<Review>eq("bookId", bookId)
                .and(Specs.eq("status", ReviewStatus.PUBLISHED))
                .and(Specs.in("rating", wanted));
        if (verifiedOnly) {
            spec = spec.and((root, query, cb) -> cb.isNotNull(root.get("orderId")));
        }
        Page<Review> found = reviews.findAll(spec,
                PageRequest.of(Math.max(page, 0), clamp(size), SortParser.parse(sort, BOOK_SORTS, NEWEST_FIRST)));
        ReviewResponse mine = caller != null && caller.isMember()
                ? reviews.findByBookIdAndMemberId(bookId, caller.memberId())
                        .map(r -> assembler.responses(List.of(r), caller, false).get(0)).orElse(null)
                : null;
        return new ReviewPage(found.getNumber(), found.getSize(), found.getTotalElements(), found.getTotalPages(),
                assembler.responses(found.getContent(), caller, false), mine);
    }

    /** RV2. Zeros when the book has no published review. */
    @Transactional(readOnly = true)
    public RatingSummary ratingSummary(UUID bookId) {
        requireVisibleBook(bookId);
        RatingView view = ratings.ratings(List.of(bookId)).get(bookId);
        if (view == null) {
            return new RatingSummary(BigDecimal.ZERO, 0, new RatingSummary.Histogram(0, 0, 0, 0, 0));
        }
        int[] h = view.histogram();
        return new RatingSummary(view.average(), view.count(), new RatingSummary.Histogram(h[0], h[1], h[2], h[3], h[4]));
    }

    /** RV3. One review per member and book; it is verified when the member has a delivered order with the book. */
    public ReviewResponse create(CallerPrincipal caller, UUID bookId, CreateReviewRequest request) {
        UUID memberId = caller.requireMember();
        requireMeaningfulBody(request.body());
        if (catalog.visibleBookIds(List.of(bookId)).isEmpty()) {
            throw new DomainException(ErrorCode.REVIEW_BOOK_NOT_AVAILABLE);
        }
        reviews.findByBookIdAndMemberId(bookId, memberId).ifPresent(existing -> {
            throw DomainException.of(ErrorCode.REVIEW_ALREADY_EXISTS, "reviewId", existing.getId());
        });
        Review review = mapper.toEntity(request);
        review.setBookId(bookId);
        review.setMemberId(memberId);
        review.setOrderId(purchases.deliveredOrderWithBook(memberId, bookId).orElse(null));
        review.setStatus(ReviewStatus.PENDING_MODERATION);
        review = reviews.saveAndFlush(review);
        log.info("Review {} created for book {} by {} (verified={})", review.getId(), bookId, caller.logId(),
                review.getOrderId() != null);
        return assembler.responses(List.of(review), caller, false).get(0);
    }

    /** RV4. A review that is not PUBLISHED is visible to its author and to moderators only. */
    @Transactional(readOnly = true)
    public ReviewResponse get(CallerPrincipal caller, UUID reviewId) {
        Review review = load(reviewId);
        boolean moderator = isModerator(caller);
        if (review.getStatus() != ReviewStatus.PUBLISHED && !moderator && !isOwner(caller, review)) {
            throw DomainException.notFound("Review");
        }
        return assembler.responses(List.of(review), caller, moderator).get(0);
    }

    /** RV5. Author only. The edit goes back to moderation. */
    public ReviewResponse update(CallerPrincipal caller, UUID reviewId, Long expectedVersion, UpdateReviewRequest request) {
        Review review = owned(caller, reviewId);
        if (review.getStatus() == ReviewStatus.REMOVED) {
            throw new DomainException(ErrorCode.REVIEW_NOT_EDITABLE);
        }
        Versions.check(review, expectedVersion);
        requireMeaningfulBody(request.body());
        mapper.update(request, review);
        review.setStatus(ReviewStatus.PENDING_MODERATION);
        review = reviews.saveAndFlush(review);
        log.info("Review {} edited by {}; back in moderation", reviewId, caller.logId());
        return assembler.responses(List.of(review), caller, false).get(0);
    }

    /** RV6. Author only, soft delete. */
    public void delete(CallerPrincipal caller, UUID reviewId, Long expectedVersion) {
        Review review = owned(caller, reviewId);
        Versions.check(review, expectedVersion);
        reviews.delete(review);
        log.info("Review {} deleted by {}", reviewId, caller.logId());
    }

    /** RV7. The signed-in member's reviews, any status. */
    @Transactional(readOnly = true)
    public PageOfReviewResponse listMine(CallerPrincipal caller, ReviewStatus status, String sort, int page, int size) {
        UUID memberId = caller.requireMember();
        Page<Review> found = reviews.findAll(
                Specs.<Review>eq("memberId", memberId).and(Specs.eq("status", status)),
                PageRequest.of(Math.max(page, 0), clamp(size), SortParser.parse(sort, MY_SORTS, NEWEST_FIRST)));
        return new PageOfReviewResponse(found.getNumber(), found.getSize(), found.getTotalElements(),
                found.getTotalPages(), assembler.responses(found.getContent(), caller, false));
    }

    private Review owned(CallerPrincipal caller, UUID reviewId) {
        UUID memberId = caller.requireMember();
        Review review = load(reviewId);
        if (!review.getMemberId().equals(memberId)) {
            throw DomainException.notFound("Review");
        }
        return review;
    }

    private Review load(UUID reviewId) {
        return reviews.findById(reviewId).orElseThrow(() -> DomainException.notFound("Review"));
    }

    private void requireVisibleBook(UUID bookId) {
        if (catalog.visibleBookIds(List.of(bookId)).isEmpty()) {
            throw DomainException.notFound("Book");
        }
    }

    /** The body is checked after trimming: at least 10 characters and not one character repeated. */
    private static void requireMeaningfulBody(String body) {
        String trimmed = body == null ? "" : body.trim();
        if (trimmed.length() < MIN_BODY_LENGTH || trimmed.chars().distinct().count() == 1) {
            throw DomainException.of(ErrorCode.VALIDATION_FAILED,
                    "body must have at least 10 characters after trimming and not repeat one character");
        }
    }

    private static short rating(Integer value) {
        if (value == null || value < 1 || value > 5) {
            throw DomainException.of(ErrorCode.VALIDATION_FAILED, "rating must be between 1 and 5");
        }
        return value.shortValue();
    }

    private static boolean isModerator(CallerPrincipal caller) {
        return caller != null && (caller.isSystem() || caller.hasRole("MODERATOR"));
    }

    private static boolean isOwner(CallerPrincipal caller, Review review) {
        return caller != null && caller.isMember() && review.getMemberId().equals(caller.memberId());
    }

    private static int clamp(int size) {
        return Math.min(Math.max(size, 1), 100);
    }
}
