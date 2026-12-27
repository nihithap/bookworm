package com.bookworm.recommendation.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.recommendation.domain.model.RelatedBook;
import com.bookworm.recommendation.domain.model.RelatedBookRelationType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code recommendation.related_book}. */
public interface RelatedBookRepository extends BaseRepository<RelatedBook> {

    /** Unique lookup, index {@code uq_related_book}. */
    Optional<RelatedBook> findByBookIdAndRelatedBookIdAndRelationType(UUID bookId, UUID relatedBookId, RelatedBookRelationType relationType);

    /** Unique lookup, index {@code uq_related_book}. */
    boolean existsByBookIdAndRelatedBookIdAndRelationType(UUID bookId, UUID relatedBookId, RelatedBookRelationType relationType);

    /** Index {@code ix_related_book_lookup}. */
    Page<RelatedBook> findByBookIdAndRelationTypeAndSortOrder(UUID bookId, RelatedBookRelationType relationType, Integer sortOrder, Pageable pageable);

    /** Index {@code ix_related_book_lookup}. */
    List<RelatedBook> findByBookIdAndRelationTypeAndSortOrder(UUID bookId, RelatedBookRelationType relationType, Integer sortOrder);

    /** Index {@code ix_related_book_related_book_id}. */
    Page<RelatedBook> findByRelatedBookId(UUID relatedBookId, Pageable pageable);

    /** Index {@code ix_related_book_related_book_id}. */
    List<RelatedBook> findByRelatedBookId(UUID relatedBookId);
}
