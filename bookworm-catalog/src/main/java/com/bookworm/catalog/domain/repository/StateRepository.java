package com.bookworm.catalog.domain.repository;

import com.bookworm.catalog.domain.model.State;
import com.bookworm.common.persistence.BaseRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code ref.state}. */
public interface StateRepository extends BaseRepository<State> {

    /** Unique lookup, index {@code uq_state_country_code}. */
    Optional<State> findByCountryIdAndCode(UUID countryId, String code);

    /** Unique lookup, index {@code uq_state_country_code}. */
    boolean existsByCountryIdAndCode(UUID countryId, String code);

    /** Index {@code ix_state_country_id}. */
    Page<State> findByCountryId(UUID countryId, Pageable pageable);

    /** Index {@code ix_state_country_id}. */
    List<State> findByCountryId(UUID countryId);
}
