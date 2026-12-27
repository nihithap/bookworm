package com.bookworm.review.application.service;

import com.bookworm.api.model.ModerationReviewResponse;
import com.bookworm.api.model.ReviewResponse;
import com.bookworm.common.persistence.Specs;
import com.bookworm.common.security.CallerPrincipal;
import com.bookworm.contracts.port.CatalogQueryPort;
import com.bookworm.contracts.port.IdentityPorts.MemberProfilePort;
import com.bookworm.review.domain.model.Review;
import com.bookworm.review.domain.model.ReviewModeration;
import com.bookworm.review.domain.model.ReviewStatus;
import com.bookworm.review.domain.repository.ReviewModerationRepository;
import com.bookworm.review.web.mapper.ReviewMapper;
import com.bookworm.review.web.mapper.ReviewModerationMapper;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;

/** Builds review responses: reviewer name, verified flag and the reason of the latest rejection. */
@Component
@RequiredArgsConstructor
public class ReviewAssembler {

    private static final String UNKNOWN_READER = "Reader";

    private final ReviewMapper reviewMapper;
    private final ReviewModerationMapper moderationMapper;
    private final ReviewModerationRepository moderations;
    private final MemberProfilePort profiles;
    private final CatalogQueryPort catalog;

    /** The rejection reason is shown to the review's owner and to moderators only. */
    public List<ReviewResponse> responses(Collection<Review> reviews, CallerPrincipal viewer, boolean moderator) {
        Map<UUID, String> names = profiles.displayNames(reviews.stream().map(Review::getMemberId).distinct().toList());
        Map<UUID, String> reasons = reasons(reviews.stream()
                .filter(r -> (r.getStatus() == ReviewStatus.REJECTED || r.getStatus() == ReviewStatus.REMOVED)
                        && (moderator || isOwner(viewer, r))).toList());
        return reviews.stream().map(r -> response(r, names, reasons)).toList();
    }

    public List<ModerationReviewResponse> moderationResponses(Collection<Review> reviews) {
        Map<UUID, String> names = profiles.displayNames(reviews.stream().map(Review::getMemberId).distinct().toList());
        Map<UUID, String> reasons = reasons(reviews.stream()
                .filter(r -> r.getStatus() == ReviewStatus.REJECTED || r.getStatus() == ReviewStatus.REMOVED).toList());
        Map<UUID, com.bookworm.api.model.BookMini> books = catalog.bookMinis(reviews.stream().map(Review::getBookId).distinct().toList());
        Map<UUID, Long> decisions = decisionCounts(reviews);
        return reviews.stream().map(r -> {
            ReviewResponse b = response(r, names, reasons);
            var book = books.get(r.getBookId());
            return new ModerationReviewResponse(b.id(), b.bookId(), b.rating(), b.title(), b.body(), b.verifiedPurchase(),
                    new ModerationReviewResponse.Reviewer(b.reviewer().displayName()), enumOf(r.getStatus()),
                    b.rejectionReason(), b.createdAt(), b.updatedAt(), b.version(), r.getMemberId(),
                    new ModerationReviewResponse.Book(r.getBookId(), book == null ? null : book.title()), r.getCreatedAt(),
                    decisions.getOrDefault(r.getId(), 0L).intValue());
        }).toList();
    }

    private ReviewResponse response(Review r, Map<UUID, String> names, Map<UUID, String> reasons) {
        ReviewResponse b = reviewMapper.toReviewResponse(r);
        return new ReviewResponse(b.id(), b.bookId(), b.rating(), b.title(), b.body(), r.getOrderId() != null,
                new ReviewResponse.Reviewer(names.getOrDefault(r.getMemberId(), UNKNOWN_READER)), b.status(),
                reasons.get(r.getId()), b.createdAt(), b.updatedAt(), b.version());
    }

    /** Latest moderation reason of each review. */
    private Map<UUID, String> reasons(Collection<Review> reviews) {
        Map<UUID, String> result = new HashMap<>();
        if (reviews.isEmpty()) {
            return result;
        }
        moderations.findAll(Specs.<ReviewModeration>in("review.id", reviews.stream().map(Review::getId).toList()),
                        Sort.by("createdAt")).forEach(m -> result.put(m.getReview().getId(), m.getReason()));
        return result;
    }

    private Map<UUID, Long> decisionCounts(Collection<Review> reviews) {
        if (reviews.isEmpty()) {
            return Map.of();
        }
        return moderations.findAll(Specs.<ReviewModeration>in("review.id", reviews.stream().map(Review::getId).toList()))
                .stream().collect(Collectors.groupingBy(m -> m.getReview().getId(), Collectors.counting()));
    }

    private static boolean isOwner(CallerPrincipal viewer, Review r) {
        return viewer != null && viewer.isMember() && r.getMemberId().equals(viewer.memberId());
    }

    private static com.bookworm.api.model.ReviewStatus enumOf(ReviewStatus s) {
        return com.bookworm.api.model.ReviewStatus.valueOf(s.name());
    }
}
