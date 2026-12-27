package com.bookworm.store.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.store.domain.model.Store;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code store.store}. */
public interface StoreRepository extends BaseRepository<Store> {

    /** Unique lookup, index {@code uq_store_code}. */
    Optional<Store> findByCode(String code);

    /** Unique lookup, index {@code uq_store_code}. */
    boolean existsByCode(String code);

    /** Index {@code ix_store_default_currency_id}. */
    Page<Store> findByDefaultCurrencyId(UUID defaultCurrencyId, Pageable pageable);

    /** Index {@code ix_store_default_currency_id}. */
    List<Store> findByDefaultCurrencyId(UUID defaultCurrencyId);

    /** Loads the aggregate with its owned collections in one query. */
    @EntityGraph(attributePaths = {"policies", "salesCatalogs"})
    Optional<Store> findWithDetailsById(UUID id);
}
