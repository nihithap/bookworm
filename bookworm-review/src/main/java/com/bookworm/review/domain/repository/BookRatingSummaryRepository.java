package com.bookworm.review.domain.repository;

import com.bookworm.review.domain.model.BookRatingSummary;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Read-only access to the materialized view {@code review.mv_book_rating_summary}. */
public interface BookRatingSummaryRepository extends Repository<BookRatingSummary, UUID> {

    Optional<BookRatingSummary> findById(UUID id);

    List<BookRatingSummary> findAllById(Iterable<UUID> ids);

    Page<BookRatingSummary> findAll(Pageable pageable);
}
