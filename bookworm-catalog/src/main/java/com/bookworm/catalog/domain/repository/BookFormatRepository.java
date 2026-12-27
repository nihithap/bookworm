package com.bookworm.catalog.domain.repository;

import com.bookworm.catalog.domain.model.BookFormat;
import com.bookworm.common.persistence.BaseRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.Optional;

/** Soft-deletable persistence for {@code ref.book_format}. */
public interface BookFormatRepository extends BaseRepository<BookFormat> {

    /** Unique lookup, index {@code uq_book_format_code}. */
    Optional<BookFormat> findByCode(String code);

    /** Unique lookup, index {@code uq_book_format_code}. */
    boolean existsByCode(String code);
}
