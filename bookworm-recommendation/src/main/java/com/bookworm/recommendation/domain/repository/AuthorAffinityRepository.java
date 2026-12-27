package com.bookworm.recommendation.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.recommendation.domain.model.AuthorAffinity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code recommendation.author_affinity}. */
public interface AuthorAffinityRepository extends BaseRepository<AuthorAffinity> {

    /** Unique lookup, index {@code uq_author_affinity}. */
    Optional<AuthorAffinity> findByTasteProfileIdAndAuthorId(UUID tasteProfileId, UUID authorId);

    /** Unique lookup, index {@code uq_author_affinity}. */
    boolean existsByTasteProfileIdAndAuthorId(UUID tasteProfileId, UUID authorId);

    /** Index {@code ix_author_affinity_author_id}. */
    Page<AuthorAffinity> findByAuthorId(UUID authorId, Pageable pageable);

    /** Index {@code ix_author_affinity_author_id}. */
    List<AuthorAffinity> findByAuthorId(UUID authorId);

    /** Index {@code ix_author_affinity_top}. */
    Page<AuthorAffinity> findByTasteProfileId(UUID tasteProfileId, Pageable pageable);

    /** Index {@code ix_author_affinity_top}. */
    List<AuthorAffinity> findByTasteProfileId(UUID tasteProfileId);
}
