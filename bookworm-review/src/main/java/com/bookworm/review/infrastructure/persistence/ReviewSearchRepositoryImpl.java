package com.bookworm.review.infrastructure.persistence;

import com.bookworm.common.persistence.SpecificationSearchSupport;
import com.bookworm.review.domain.model.Review;
import com.bookworm.review.domain.repository.ReviewSearchCriteria;
import com.bookworm.review.domain.repository.ReviewSearchRepository;
import jakarta.persistence.EntityManager;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Adapter for the search port: runs the criteria as a JPA {@code Specification}. */
@Component
@Transactional(readOnly = true)
class ReviewSearchRepositoryImpl extends SpecificationSearchSupport<Review> implements ReviewSearchRepository {

    ReviewSearchRepositoryImpl(EntityManager entityManager) {
        super(Review.class, entityManager);
    }

    @Override
    public Page<Review> search(ReviewSearchCriteria criteria, Pageable pageable) {
        return findAll(ReviewSpecifications.matching(criteria), pageable);
    }
}
