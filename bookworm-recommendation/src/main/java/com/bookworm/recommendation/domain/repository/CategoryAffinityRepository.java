package com.bookworm.recommendation.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.recommendation.domain.model.CategoryAffinity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code recommendation.category_affinity}. */
public interface CategoryAffinityRepository extends BaseRepository<CategoryAffinity> {

    /** Unique lookup, index {@code uq_category_affinity}. */
    Optional<CategoryAffinity> findByTasteProfileIdAndCategoryId(UUID tasteProfileId, UUID categoryId);

    /** Unique lookup, index {@code uq_category_affinity}. */
    boolean existsByTasteProfileIdAndCategoryId(UUID tasteProfileId, UUID categoryId);

    /** Index {@code ix_category_affinity_category_id}. */
    Page<CategoryAffinity> findByCategoryId(UUID categoryId, Pageable pageable);

    /** Index {@code ix_category_affinity_category_id}. */
    List<CategoryAffinity> findByCategoryId(UUID categoryId);

    /** Index {@code ix_category_affinity_top}. */
    Page<CategoryAffinity> findByTasteProfileId(UUID tasteProfileId, Pageable pageable);

    /** Index {@code ix_category_affinity_top}. */
    List<CategoryAffinity> findByTasteProfileId(UUID tasteProfileId);
}
