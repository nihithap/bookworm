package com.bookworm.common.persistence;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.repository.NoRepositoryBean;
import org.springframework.data.repository.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Read and insert-only repository for ledger and history tables
 * (built from {@code platform.audit_base_append}).
 *
 * <p>The database rejects every UPDATE on these tables, so this interface offers no update-style or
 * delete operations: {@code save} is for new rows only. Reads support pagination, sorting and
 * specifications.
 */
@NoRepositoryBean
public interface AppendOnlyRepository<T extends AppendOnlyEntity>
        extends Repository<T, UUID>, ReadSpecificationExecutor<T> {

    /** Inserts a new row. Saving an existing, already persisted row is a no-op (the entity is immutable). */
    <S extends T> S save(S entity);

    <S extends T> List<S> saveAll(Iterable<S> entities);

    Optional<T> findById(UUID id);

    boolean existsById(UUID id);

    long count();

    List<T> findAll(Sort sort);

    Page<T> findAll(Pageable pageable);
}
