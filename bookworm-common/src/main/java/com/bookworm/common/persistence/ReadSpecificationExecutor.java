package com.bookworm.common.persistence;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.lang.Nullable;

import java.util.List;
import java.util.Optional;

/**
 * Read-only subset of {@link org.springframework.data.jpa.repository.JpaSpecificationExecutor}.
 *
 * <p>The signatures are identical to the ones Spring Data JPA implements in {@code SimpleJpaRepository},
 * so they are routed automatically. The delete operations of the full executor are left out on purpose.
 */
public interface ReadSpecificationExecutor<T> {

    Optional<T> findOne(@Nullable Specification<T> spec);

    List<T> findAll(@Nullable Specification<T> spec);

    Page<T> findAll(@Nullable Specification<T> spec, Pageable pageable);

    List<T> findAll(@Nullable Specification<T> spec, Sort sort);

    long count(@Nullable Specification<T> spec);

    boolean exists(Specification<T> spec);
}
