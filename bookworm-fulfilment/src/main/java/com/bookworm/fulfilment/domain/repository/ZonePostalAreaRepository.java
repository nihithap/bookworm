package com.bookworm.fulfilment.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.fulfilment.domain.model.ZonePostalArea;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code fulfilment.zone_postal_area}. */
public interface ZonePostalAreaRepository extends BaseRepository<ZonePostalArea> {

    /** Unique lookup, index {@code uq_zone_postal_area_postal}. */
    Optional<ZonePostalArea> findByPostalAreaId(UUID postalAreaId);

    /** Unique lookup, index {@code uq_zone_postal_area_postal}. */
    boolean existsByPostalAreaId(UUID postalAreaId);

    /** Index {@code ix_zone_postal_area_zone_id}. */
    Page<ZonePostalArea> findByShippingZoneId(UUID shippingZoneId, Pageable pageable);

    /** Index {@code ix_zone_postal_area_zone_id}. */
    List<ZonePostalArea> findByShippingZoneId(UUID shippingZoneId);
}
