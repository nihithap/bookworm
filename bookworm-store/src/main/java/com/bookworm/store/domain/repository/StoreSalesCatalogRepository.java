package com.bookworm.store.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.store.domain.model.StoreSalesCatalog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code store.store_sales_catalog}. */
public interface StoreSalesCatalogRepository extends BaseRepository<StoreSalesCatalog> {

    /** Unique lookup, index {@code uq_store_sales_catalog}. */
    Optional<StoreSalesCatalog> findByStoreIdAndSalesCatalogId(UUID storeId, UUID salesCatalogId);

    /** Unique lookup, index {@code uq_store_sales_catalog}. */
    boolean existsByStoreIdAndSalesCatalogId(UUID storeId, UUID salesCatalogId);

    /** Index {@code ix_store_sales_catalog_catalog_id}. */
    Page<StoreSalesCatalog> findBySalesCatalogId(UUID salesCatalogId, Pageable pageable);

    /** Index {@code ix_store_sales_catalog_catalog_id}. */
    List<StoreSalesCatalog> findBySalesCatalogId(UUID salesCatalogId);
}
