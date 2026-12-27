package com.bookworm.common.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.repository.NoRepositoryBean;

import java.util.UUID;

/**
 * Base repository for every mutable entity (tables built from {@code platform.audit_base}).
 *
 * <ul>
 *   <li><b>Pagination and sorting:</b> inherited from {@link JpaRepository}
 *       ({@code findAll(Pageable)}, {@code findAll(Sort)}). Derived query methods accept a
 *       {@code Pageable} and return {@code Page} or {@code Slice}.
 *   <li><b>Specifications:</b> {@link JpaSpecificationExecutor} ({@code findAll(spec, pageable)},
 *       {@code count(spec)}, {@code exists(spec)}). Null-safe building blocks are in {@link Specs}.
 *   <li><b>Soft delete:</b> {@code delete(...)} is turned into {@code UPDATE ... SET is_deleted = true}
 *       by the entity's {@code @SQLDelete}. Queries never return soft-deleted rows.
 * </ul>
 */
@NoRepositoryBean
public interface BaseRepository<T extends AuditedEntity>
        extends JpaRepository<T, UUID>, JpaSpecificationExecutor<T> {
}
