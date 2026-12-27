package com.bookworm.catalog.domain.repository;

import com.bookworm.catalog.domain.model.BookCategory;
import com.bookworm.common.persistence.BaseRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code catalog.book_category}. */
public interface BookCategoryRepository extends BaseRepository<BookCategory> {

    /** Unique lookup, index {@code uq_book_category}. */
    Optional<BookCategory> findByBookIdAndCategoryId(UUID bookId, UUID categoryId);

    /** Unique lookup, index {@code uq_book_category}. */
    boolean existsByBookIdAndCategoryId(UUID bookId, UUID categoryId);

    /** Index {@code ix_book_category_category_book}. */
    Page<BookCategory> findByCategoryIdAndBookId(UUID categoryId, UUID bookId, Pageable pageable);

    /** Index {@code ix_book_category_category_book}. */
    List<BookCategory> findByCategoryIdAndBookId(UUID categoryId, UUID bookId);

    /** Index {@code uq_book_category_primary}. */
    Page<BookCategory> findByBookId(UUID bookId, Pageable pageable);

    /** Index {@code uq_book_category_primary}. */
    List<BookCategory> findByBookId(UUID bookId);
}
