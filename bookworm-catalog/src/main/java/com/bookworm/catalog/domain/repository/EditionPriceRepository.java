package com.bookworm.catalog.domain.repository;

import com.bookworm.catalog.domain.model.EditionPrice;
import com.bookworm.common.persistence.BaseRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** Soft-deletable persistence for {@code catalog.edition_price}. */
public interface EditionPriceRepository extends BaseRepository<EditionPrice> {

    /** The price of an edition in a currency that is valid at {@code at} (latest {@code validFrom} wins). */
    @Query("""
            select p from EditionPrice p
            where p.edition.id = :editionId and p.currency.id = :currencyId
              and p.validFrom <= :at and (p.validTo is null or p.validTo > :at)
            order by p.validFrom desc
            """)
    List<EditionPrice> findEffective(@Param("editionId") UUID editionId, @Param("currencyId") UUID currencyId,
                                     @Param("at") Instant at);

    /** Prices valid at {@code at} for many editions in one query, for listing pages. */
    @Query("""
            select p from EditionPrice p
            where p.edition.id in :editionIds and p.currency.id = :currencyId
              and p.validFrom <= :at and (p.validTo is null or p.validTo > :at)
            order by p.validFrom desc
            """)
    List<EditionPrice> findEffectiveForEditions(@Param("editionIds") Collection<UUID> editionIds,
                                                @Param("currencyId") UUID currencyId, @Param("at") Instant at);

    /** Index {@code ix_edition_price_currency_id}. */
    Page<EditionPrice> findByCurrencyId(UUID currencyId, Pageable pageable);

    /** Index {@code ix_edition_price_currency_id}. */
    List<EditionPrice> findByCurrencyId(UUID currencyId);

    /** Index {@code ix_edition_price_history}. */
    Page<EditionPrice> findByEditionIdAndCurrencyId(UUID editionId, UUID currencyId, Pageable pageable);

    /** Index {@code ix_edition_price_history}. */
    List<EditionPrice> findByEditionIdAndCurrencyId(UUID editionId, UUID currencyId);
}
