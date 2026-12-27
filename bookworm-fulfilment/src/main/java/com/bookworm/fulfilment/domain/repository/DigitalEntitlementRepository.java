package com.bookworm.fulfilment.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.fulfilment.domain.model.DigitalEntitlement;
import com.bookworm.fulfilment.domain.model.EntitlementStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code fulfilment.digital_entitlement}. */
public interface DigitalEntitlementRepository extends BaseRepository<DigitalEntitlement> {

    /** Unique lookup, index {@code uq_digital_entitlement_line}. */
    Optional<DigitalEntitlement> findByOrderLineId(UUID orderLineId);

    /** Unique lookup, index {@code uq_digital_entitlement_line}. */
    boolean existsByOrderLineId(UUID orderLineId);

    /** Index {@code ix_digital_entitlement_edition_id}. */
    Page<DigitalEntitlement> findByEditionId(UUID editionId, Pageable pageable);

    /** Index {@code ix_digital_entitlement_edition_id}. */
    List<DigitalEntitlement> findByEditionId(UUID editionId);

    /** Index {@code ix_digital_entitlement_member}. */
    Page<DigitalEntitlement> findByMemberIdAndStatus(UUID memberId, EntitlementStatus status, Pageable pageable);

    /** Index {@code ix_digital_entitlement_member}. */
    List<DigitalEntitlement> findByMemberIdAndStatus(UUID memberId, EntitlementStatus status);
}
