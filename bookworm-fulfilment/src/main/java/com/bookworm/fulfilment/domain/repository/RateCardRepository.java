package com.bookworm.fulfilment.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.fulfilment.domain.model.RateCard;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code fulfilment.rate_card}. */
public interface RateCardRepository extends BaseRepository<RateCard> {

    /** Unique lookup, index {@code uq_rate_card_store_from}. */
    Optional<RateCard> findByStoreIdAndValidFrom(UUID storeId, LocalDate validFrom);

    /** Unique lookup, index {@code uq_rate_card_store_from}. */
    boolean existsByStoreIdAndValidFrom(UUID storeId, LocalDate validFrom);

    /** Index {@code ix_rate_card_currency_id}. */
    Page<RateCard> findByCurrencyId(UUID currencyId, Pageable pageable);

    /** Index {@code ix_rate_card_currency_id}. */
    List<RateCard> findByCurrencyId(UUID currencyId);

    /** Loads the aggregate with its owned collections in one query. */
    @EntityGraph(attributePaths = {"rules"})
    Optional<RateCard> findWithDetailsById(UUID id);
}
