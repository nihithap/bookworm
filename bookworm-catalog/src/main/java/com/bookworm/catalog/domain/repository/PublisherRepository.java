package com.bookworm.catalog.domain.repository;

import com.bookworm.catalog.domain.model.Publisher;
import com.bookworm.common.persistence.BaseRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.Optional;

/** Soft-deletable persistence for {@code catalog.publisher}. */
public interface PublisherRepository extends BaseRepository<Publisher> {

    /** Unique lookup, index {@code uq_publisher_slug}. */
    Optional<Publisher> findBySlug(String slug);

    /** Unique lookup, index {@code uq_publisher_slug}. */
    boolean existsBySlug(String slug);
}
