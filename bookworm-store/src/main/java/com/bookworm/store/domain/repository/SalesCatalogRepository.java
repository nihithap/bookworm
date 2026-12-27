package com.bookworm.store.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.store.domain.model.SalesCatalog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code store.sales_catalog}. */
public interface SalesCatalogRepository extends BaseRepository<SalesCatalog> {

    /** Unique lookup, index {@code uq_sales_catalog_code}. */
    Optional<SalesCatalog> findByCode(String code);

    /** Unique lookup, index {@code uq_sales_catalog_code}. */
    boolean existsByCode(String code);

    /** Index {@code ix_sales_catalog_required_entitlement_id}. */
    Page<SalesCatalog> findByRequiredEntitlementId(UUID requiredEntitlementId, Pageable pageable);

    /** Index {@code ix_sales_catalog_required_entitlement_id}. */
    List<SalesCatalog> findByRequiredEntitlementId(UUID requiredEntitlementId);
}
