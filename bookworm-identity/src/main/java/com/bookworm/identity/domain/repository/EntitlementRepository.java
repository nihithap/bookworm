package com.bookworm.identity.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.identity.domain.model.Entitlement;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.Optional;

/** Soft-deletable persistence for {@code identity.entitlement}. */
public interface EntitlementRepository extends BaseRepository<Entitlement> {

    /** Unique lookup, index {@code uq_entitlement_code}. */
    Optional<Entitlement> findByCode(String code);

    /** Unique lookup, index {@code uq_entitlement_code}. */
    boolean existsByCode(String code);
}
