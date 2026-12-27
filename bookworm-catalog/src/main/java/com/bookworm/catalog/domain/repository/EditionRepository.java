package com.bookworm.catalog.domain.repository;

import com.bookworm.catalog.domain.model.AvailabilityStatus;
import com.bookworm.catalog.domain.model.Edition;
import com.bookworm.common.persistence.BaseRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code catalog.edition}. */
public interface EditionRepository extends BaseRepository<Edition> {

    /** Unique lookup, index {@code uq_edition_isbn13}. */
    Optional<Edition> findByIsbn13(String isbn13);

    /** Unique lookup, index {@code uq_edition_isbn13}. */
    boolean existsByIsbn13(String isbn13);

    /** Index {@code ix_edition_book_format_language}. */
    Page<Edition> findByBookIdAndFormatIdAndLanguageId(UUID bookId, UUID formatId, UUID languageId, Pageable pageable);

    /** Index {@code ix_edition_book_format_language}. */
    List<Edition> findByBookIdAndFormatIdAndLanguageId(UUID bookId, UUID formatId, UUID languageId);

    /** Index {@code ix_edition_filters}. */
    Page<Edition> findByLanguageIdAndFormatIdAndAvailabilityStatus(UUID languageId, UUID formatId, AvailabilityStatus availabilityStatus, Pageable pageable);

    /** Index {@code ix_edition_filters}. */
    List<Edition> findByLanguageIdAndFormatIdAndAvailabilityStatus(UUID languageId, UUID formatId, AvailabilityStatus availabilityStatus);

    /** Index {@code ix_edition_format_id}. */
    Page<Edition> findByFormatId(UUID formatId, Pageable pageable);

    /** Index {@code ix_edition_format_id}. */
    List<Edition> findByFormatId(UUID formatId);

    /** Loads the aggregate with its owned collections in one query. */
    @EntityGraph(attributePaths = {"prices"})
    Optional<Edition> findWithDetailsById(UUID id);
}
