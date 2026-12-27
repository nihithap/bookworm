package com.bookworm.review.domain.repository;

import com.bookworm.review.domain.model.Review;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/**
 * Search port for reviews. Kept apart from the Spring Data repository: it is implemented in {@code infrastructure.persistence}
 * and injected next to the repository.
 */
public interface ReviewSearchRepository {

    /** Reviews matching all given filters; ordering comes from {@code pageable}. */
    Page<Review> search(ReviewSearchCriteria criteria, Pageable pageable);
}
