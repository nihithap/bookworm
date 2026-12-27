package com.bookworm.catalog.domain.repository;

import com.bookworm.catalog.domain.model.Country;
import com.bookworm.common.persistence.BaseRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.Optional;

/** Soft-deletable persistence for {@code ref.country}. */
public interface CountryRepository extends BaseRepository<Country> {

    /** Unique lookup, index {@code uq_country_iso2}. */
    Optional<Country> findByIso2(String iso2);

    /** Unique lookup, index {@code uq_country_iso2}. */
    boolean existsByIso2(String iso2);
}
