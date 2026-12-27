package com.bookworm.ordering.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.ordering.domain.model.OrderAddress;
import com.bookworm.ordering.domain.model.OrderAddressType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code ordering.order_address}. */
public interface OrderAddressRepository extends BaseRepository<OrderAddress> {

    /** Unique lookup, index {@code uq_order_address_type}. */
    Optional<OrderAddress> findByCustomerOrderIdAndAddressType(UUID customerOrderId, OrderAddressType addressType);

    /** Unique lookup, index {@code uq_order_address_type}. */
    boolean existsByCustomerOrderIdAndAddressType(UUID customerOrderId, OrderAddressType addressType);
}
