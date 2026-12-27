package com.bookworm.recommendation.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.recommendation.domain.model.TasteProfile;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;

import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code recommendation.taste_profile}. */
public interface TasteProfileRepository extends BaseRepository<TasteProfile> {

    /** Unique lookup, index {@code uq_taste_profile_member}. */
    Optional<TasteProfile> findByMemberId(UUID memberId);

    /** Unique lookup, index {@code uq_taste_profile_member}. */
    boolean existsByMemberId(UUID memberId);

    /** Loads the aggregate with its owned collections in one query. */
    @EntityGraph(attributePaths = {"categoryAffinities", "authorAffinities"})
    Optional<TasteProfile> findWithDetailsById(UUID id);
}
