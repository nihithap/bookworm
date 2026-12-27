package com.bookworm.catalog.domain.repository;

import com.bookworm.catalog.domain.model.Currency;
import com.bookworm.common.persistence.BaseRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.Optional;

/** Soft-deletable persistence for {@code ref.currency}. */
public interface CurrencyRepository extends BaseRepository<Currency> {

    /** Unique lookup, index {@code uq_currency_code}. */
    Optional<Currency> findByCode(String code);

    /** Unique lookup, index {@code uq_currency_code}. */
    boolean existsByCode(String code);
}
