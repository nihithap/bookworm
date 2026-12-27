package com.bookworm.catalog.domain.repository;

import com.bookworm.catalog.domain.model.Category;
import com.bookworm.common.persistence.BaseRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code catalog.category}. */
public interface CategoryRepository extends BaseRepository<Category> {

    /** Root categories. */
    Page<Category> findByParentCategoryIsNull(Pageable pageable);

    /** Unique lookup, index {@code uq_category_slug}. */
    Optional<Category> findBySlug(String slug);

    /** Unique lookup, index {@code uq_category_slug}. */
    boolean existsBySlug(String slug);

    /** Index {@code ix_category_parent_sort}. */
    Page<Category> findByParentCategoryIdAndSortOrder(UUID parentCategoryId, Integer sortOrder, Pageable pageable);

    /** Index {@code ix_category_parent_sort}. */
    List<Category> findByParentCategoryIdAndSortOrder(UUID parentCategoryId, Integer sortOrder);
}
