package com.bookworm.catalog.domain.repository;

import com.bookworm.catalog.domain.model.BookAuthor;
import com.bookworm.common.persistence.BaseRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code catalog.book_author}. */
public interface BookAuthorRepository extends BaseRepository<BookAuthor> {

    /** Unique lookup, index {@code uq_book_author}. */
    Optional<BookAuthor> findByBookIdAndAuthorId(UUID bookId, UUID authorId);

    /** Unique lookup, index {@code uq_book_author}. */
    boolean existsByBookIdAndAuthorId(UUID bookId, UUID authorId);

    /** Unique lookup, index {@code uq_book_author_order}. */
    Optional<BookAuthor> findByBookIdAndAuthorOrder(UUID bookId, Short authorOrder);

    /** Unique lookup, index {@code uq_book_author_order}. */
    boolean existsByBookIdAndAuthorOrder(UUID bookId, Short authorOrder);

    /** Index {@code ix_book_author_author_book}. */
    Page<BookAuthor> findByAuthorIdAndBookId(UUID authorId, UUID bookId, Pageable pageable);

    /** Index {@code ix_book_author_author_book}. */
    List<BookAuthor> findByAuthorIdAndBookId(UUID authorId, UUID bookId);
}
