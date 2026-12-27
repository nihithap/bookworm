package com.bookworm.recommendation.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.recommendation.domain.model.BestsellerList;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code recommendation.bestseller_list}. */
public interface BestsellerListRepository extends BaseRepository<BestsellerList> {

    /** Index {@code ix_bestseller_list_category_id}. */
    Page<BestsellerList> findByCategoryId(UUID categoryId, Pageable pageable);

    /** Index {@code ix_bestseller_list_category_id}. */
    List<BestsellerList> findByCategoryId(UUID categoryId);

    /** Loads the aggregate with its owned collections in one query. */
    @EntityGraph(attributePaths = {"entries"})
    Optional<BestsellerList> findWithDetailsById(UUID id);
}
