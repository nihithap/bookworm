package com.bookworm.fulfilment.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.fulfilment.domain.model.RateRule;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code fulfilment.rate_rule}. */
public interface RateRuleRepository extends BaseRepository<RateRule> {

    /** Unique lookup, index {@code uq_rate_rule_band}. */
    Optional<RateRule> findByRateCardIdAndShippingZoneIdAndShippingMethodIdAndMinWeightGrams(UUID rateCardId, UUID shippingZoneId, UUID shippingMethodId, Integer minWeightGrams);

    /** Unique lookup, index {@code uq_rate_rule_band}. */
    boolean existsByRateCardIdAndShippingZoneIdAndShippingMethodIdAndMinWeightGrams(UUID rateCardId, UUID shippingZoneId, UUID shippingMethodId, Integer minWeightGrams);

    /** Index {@code ix_rate_rule_lookup}. */
    Page<RateRule> findByRateCardIdAndShippingZoneIdAndShippingMethodIdAndMinWeightGramsAndMaxWeightGrams(UUID rateCardId, UUID shippingZoneId, UUID shippingMethodId, Integer minWeightGrams, Integer maxWeightGrams, Pageable pageable);

    /** Index {@code ix_rate_rule_lookup}. */
    List<RateRule> findByRateCardIdAndShippingZoneIdAndShippingMethodIdAndMinWeightGramsAndMaxWeightGrams(UUID rateCardId, UUID shippingZoneId, UUID shippingMethodId, Integer minWeightGrams, Integer maxWeightGrams);

    /** Index {@code ix_rate_rule_method_id}. */
    Page<RateRule> findByShippingMethodId(UUID shippingMethodId, Pageable pageable);

    /** Index {@code ix_rate_rule_method_id}. */
    List<RateRule> findByShippingMethodId(UUID shippingMethodId);

    /** Index {@code ix_rate_rule_zone_id}. */
    Page<RateRule> findByShippingZoneId(UUID shippingZoneId, Pageable pageable);

    /** Index {@code ix_rate_rule_zone_id}. */
    List<RateRule> findByShippingZoneId(UUID shippingZoneId);
}
