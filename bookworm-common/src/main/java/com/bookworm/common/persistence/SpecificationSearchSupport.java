package com.bookworm.common.persistence;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.support.SimpleJpaRepository;

import jakarta.persistence.EntityManager;
import java.util.UUID;

/**
 * Base class for the {@code *SearchRepositoryImpl} fragments of custom search methods.
 *
 * <p>A fragment implementation cannot call the repository it is part of, so this class carries its own
 * {@link SimpleJpaRepository}. That gives the fragment the same paging, sorting, count and soft-delete
 * behaviour as the repository itself, with the query defined by a {@link Specification}.
 */
public abstract class SpecificationSearchSupport<T> {

    private final SimpleJpaRepository<T, UUID> executor;

    protected SpecificationSearchSupport(Class<T> entityType, EntityManager entityManager) {
        this.executor = new SimpleJpaRepository<>(entityType, entityManager);
    }

    protected Page<T> findAll(Specification<T> specification, Pageable pageable) {
        return executor.findAll(specification, pageable);
    }
}
