package com.bookworm.catalog.domain.repository;

import com.bookworm.catalog.domain.model.Book;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/**
 * Search port for books. Kept apart from the Spring Data repository: it is implemented in {@code infrastructure.persistence}
 * and injected next to the repository.
 */
public interface BookSearchRepository {

    /**
     * Searches books with the given filters. Paging and sorting come from {@code pageable}; when it is
     * unsorted the {@link BookSearchCriteria#sort()} order applies.
     */
    Page<Book> search(BookSearchCriteria criteria, Pageable pageable);
}
