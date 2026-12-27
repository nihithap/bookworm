package com.bookworm.identity.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.identity.domain.model.Role;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;

import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code identity.role}. */
public interface RoleRepository extends BaseRepository<Role> {

    /** Unique lookup, index {@code uq_role_code}. */
    Optional<Role> findByCode(String code);

    /** Unique lookup, index {@code uq_role_code}. */
    boolean existsByCode(String code);

    /** Loads the aggregate with its owned collections in one query. */
    @EntityGraph(attributePaths = {"entitlements"})
    Optional<Role> findWithDetailsById(UUID id);
}
