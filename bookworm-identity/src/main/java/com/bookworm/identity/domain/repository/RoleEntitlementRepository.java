package com.bookworm.identity.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.identity.domain.model.RoleEntitlement;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code identity.role_entitlement}. */
public interface RoleEntitlementRepository extends BaseRepository<RoleEntitlement> {

    /** Unique lookup, index {@code uq_role_entitlement}. */
    Optional<RoleEntitlement> findByRoleIdAndEntitlementId(UUID roleId, UUID entitlementId);

    /** Unique lookup, index {@code uq_role_entitlement}. */
    boolean existsByRoleIdAndEntitlementId(UUID roleId, UUID entitlementId);

    /** Index {@code ix_role_entitlement_entitlement_id}. */
    Page<RoleEntitlement> findByEntitlementId(UUID entitlementId, Pageable pageable);

    /** Index {@code ix_role_entitlement_entitlement_id}. */
    List<RoleEntitlement> findByEntitlementId(UUID entitlementId);
}
