package com.bookworm.catalog.domain.repository;

import com.bookworm.catalog.domain.model.Language;
import com.bookworm.common.persistence.BaseRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.Optional;

/** Soft-deletable persistence for {@code ref.language}. */
public interface LanguageRepository extends BaseRepository<Language> {

    /** Unique lookup, index {@code uq_language_iso_code}. */
    Optional<Language> findByIsoCode(String isoCode);

    /** Unique lookup, index {@code uq_language_iso_code}. */
    boolean existsByIsoCode(String isoCode);
}
