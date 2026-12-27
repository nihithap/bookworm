package com.bookworm.review.infrastructure.persistence;

import com.bookworm.common.persistence.Specs;
import com.bookworm.review.domain.model.Review;
import com.bookworm.review.domain.repository.ReviewSearchCriteria;
import org.springframework.data.jpa.domain.Specification;

final class ReviewSpecifications {

    private ReviewSpecifications() {
    }

    static Specification<Review> matching(ReviewSearchCriteria c) {
        return Specs.<Review>eq("bookId", c.bookId())
                .and(Specs.eq("memberId", c.memberId()))
                .and(Specs.in("status", c.statuses()))
                .and(Specs.ge("rating", c.minRating()))
                .and(Specs.le("rating", c.maxRating()))
                .and(Specs.inRange("createdAt", c.createdFrom(), c.createdTo()))
                .and(Specs.anyContainsIgnoreCase(c.text(), "title", "body"));
    }
}
