package com.bookworm.identity.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.identity.domain.model.MemberEntitlement;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code identity.member_entitlement}. */
public interface MemberEntitlementRepository extends BaseRepository<MemberEntitlement> {

    /** Unique lookup, index {@code uq_member_entitlement}. */
    Optional<MemberEntitlement> findByMemberIdAndEntitlementId(UUID memberId, UUID entitlementId);

    /** Unique lookup, index {@code uq_member_entitlement}. */
    boolean existsByMemberIdAndEntitlementId(UUID memberId, UUID entitlementId);

    /** Index {@code ix_member_entitlement_entitlement_id}. */
    Page<MemberEntitlement> findByEntitlementId(UUID entitlementId, Pageable pageable);

    /** Index {@code ix_member_entitlement_entitlement_id}. */
    List<MemberEntitlement> findByEntitlementId(UUID entitlementId);
}
