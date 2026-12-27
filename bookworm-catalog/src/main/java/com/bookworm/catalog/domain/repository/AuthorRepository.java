package com.bookworm.catalog.domain.repository;

import com.bookworm.catalog.domain.model.Author;
import com.bookworm.common.persistence.BaseRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.Optional;

/** Soft-deletable persistence for {@code catalog.author}. */
public interface AuthorRepository extends BaseRepository<Author> {

    /** Unique lookup, index {@code uq_author_slug}. */
    Optional<Author> findBySlug(String slug);

    /** Unique lookup, index {@code uq_author_slug}. */
    boolean existsBySlug(String slug);
}
