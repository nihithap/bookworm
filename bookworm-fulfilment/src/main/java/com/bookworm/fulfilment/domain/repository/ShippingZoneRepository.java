package com.bookworm.fulfilment.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.fulfilment.domain.model.ShippingZone;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;

import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code fulfilment.shipping_zone}. */
public interface ShippingZoneRepository extends BaseRepository<ShippingZone> {

    /** Unique lookup, index {@code uq_shipping_zone_code}. */
    Optional<ShippingZone> findByCode(String code);

    /** Unique lookup, index {@code uq_shipping_zone_code}. */
    boolean existsByCode(String code);

    /** Loads the aggregate with its owned collections in one query. */
    @EntityGraph(attributePaths = {"postalAreas"})
    Optional<ShippingZone> findWithDetailsById(UUID id);
}
