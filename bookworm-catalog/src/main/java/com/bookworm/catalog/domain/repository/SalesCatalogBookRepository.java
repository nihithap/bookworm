package com.bookworm.catalog.domain.repository;

import com.bookworm.catalog.domain.model.SalesCatalogBook;
import com.bookworm.common.persistence.BaseRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code catalog.sales_catalog_book}. */
public interface SalesCatalogBookRepository extends BaseRepository<SalesCatalogBook> {

    /** Unique lookup, index {@code uq_sales_catalog_book}. */
    Optional<SalesCatalogBook> findBySalesCatalogIdAndBookId(UUID salesCatalogId, UUID bookId);

    /** Unique lookup, index {@code uq_sales_catalog_book}. */
    boolean existsBySalesCatalogIdAndBookId(UUID salesCatalogId, UUID bookId);

    /** Index {@code ix_sales_catalog_book_book_id}. */
    Page<SalesCatalogBook> findByBookId(UUID bookId, Pageable pageable);

    /** Index {@code ix_sales_catalog_book_book_id}. */
    List<SalesCatalogBook> findByBookId(UUID bookId);
}
