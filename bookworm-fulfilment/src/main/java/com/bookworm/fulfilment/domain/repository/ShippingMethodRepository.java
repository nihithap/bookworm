package com.bookworm.fulfilment.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.fulfilment.domain.model.ShippingMethod;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.Optional;

/** Soft-deletable persistence for {@code fulfilment.shipping_method}. */
public interface ShippingMethodRepository extends BaseRepository<ShippingMethod> {

    /** Unique lookup, index {@code uq_shipping_method_code}. */
    Optional<ShippingMethod> findByCode(String code);

    /** Unique lookup, index {@code uq_shipping_method_code}. */
    boolean existsByCode(String code);
}
