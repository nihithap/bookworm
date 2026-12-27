package com.bookworm.fulfilment.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.fulfilment.domain.model.Carrier;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.Optional;

/** Soft-deletable persistence for {@code fulfilment.carrier}. */
public interface CarrierRepository extends BaseRepository<Carrier> {

    /** Unique lookup, index {@code uq_carrier_code}. */
    Optional<Carrier> findByCode(String code);

    /** Unique lookup, index {@code uq_carrier_code}. */
    boolean existsByCode(String code);
}
