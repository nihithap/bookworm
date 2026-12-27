package com.bookworm.catalog.infrastructure.persistence;

import com.bookworm.catalog.domain.model.Book;
import com.bookworm.catalog.domain.repository.BookSearchCriteria;
import com.bookworm.catalog.domain.repository.BookSearchRepository;
import com.bookworm.common.persistence.SpecificationSearchSupport;
import jakarta.persistence.EntityManager;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Adapter for the search port: runs the criteria as a JPA {@code Specification}. */
@Component
@Transactional(readOnly = true)
class BookSearchRepositoryImpl extends SpecificationSearchSupport<Book> implements BookSearchRepository {

    BookSearchRepositoryImpl(EntityManager entityManager) {
        super(Book.class, entityManager);
    }

    @Override
    public Page<Book> search(BookSearchCriteria criteria, Pageable pageable) {
        return findAll(BookSpecifications.matching(criteria), pageable);
    }
}
