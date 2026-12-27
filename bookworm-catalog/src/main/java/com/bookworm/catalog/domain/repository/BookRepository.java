package com.bookworm.catalog.domain.repository;

import com.bookworm.catalog.domain.model.Book;
import com.bookworm.catalog.domain.model.BookStatus;
import com.bookworm.common.persistence.BaseRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code catalog.book}. */
public interface BookRepository extends BaseRepository<Book> {

    /**
     * PostgreSQL full-text search over title, subtitle and description, best match first. Backed by index
     * {@code ix_book_fulltext}. {@code pageable} must be unsorted because the ranking order is part of the query.
     */
    @Query(value = """
            select b.* from catalog.book b
            where not b.is_deleted
              and to_tsvector('simple', coalesce(b.title, '') || ' ' || coalesce(b.subtitle, '') || ' ' || coalesce(b.description, ''))
                  @@ plainto_tsquery('simple', :q)
            order by ts_rank(to_tsvector('simple', coalesce(b.title, '') || ' ' || coalesce(b.subtitle, '') || ' ' || coalesce(b.description, '')),
                             plainto_tsquery('simple', :q)) desc, b.id
            """,
            countQuery = """
            select count(*) from catalog.book b
            where not b.is_deleted
              and to_tsvector('simple', coalesce(b.title, '') || ' ' || coalesce(b.subtitle, '') || ' ' || coalesce(b.description, ''))
                  @@ plainto_tsquery('simple', :q)
            """,
            nativeQuery = true)
    Page<Book> fullTextSearch(@Param("q") String q, Pageable pageable);

    /** Unique lookup, index {@code uq_book_slug}. */
    Optional<Book> findBySlug(String slug);

    /** Unique lookup, index {@code uq_book_slug}. */
    boolean existsBySlug(String slug);

    /** Index {@code ix_book_publisher_status}. */
    Page<Book> findByPublisherIdAndStatus(UUID publisherId, BookStatus status, Pageable pageable);

    /** Index {@code ix_book_publisher_status}. */
    List<Book> findByPublisherIdAndStatus(UUID publisherId, BookStatus status);

    /** Index {@code ix_book_status_published_at}. */
    Page<Book> findByStatus(BookStatus status, Pageable pageable);

    /** Index {@code ix_book_status_published_at}. */
    List<Book> findByStatus(BookStatus status);

    /** Loads the aggregate with its owned collections in one query. */
    @EntityGraph(attributePaths = {"bookAuthors", "bookCategories", "editions"})
    Optional<Book> findWithDetailsById(UUID id);
}
