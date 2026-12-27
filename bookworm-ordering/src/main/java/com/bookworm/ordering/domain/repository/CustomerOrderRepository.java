package com.bookworm.ordering.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.ordering.domain.model.CustomerOrder;
import com.bookworm.ordering.domain.model.OrderStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code ordering.customer_order}. */
public interface CustomerOrderRepository extends BaseRepository<CustomerOrder> {

    /** Loads the row with {@code SELECT ... FOR UPDATE}; waits for a competing lock holder (bound the wait with PostgreSQL {@code lock_timeout}). Call inside a transaction. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from CustomerOrder e where e.id = :id")
    Optional<CustomerOrder> lockById(@Param("id") UUID id);

    /** Unique lookup, index {@code uq_customer_order_checkout}. */
    Optional<CustomerOrder> findByCheckoutSessionId(UUID checkoutSessionId);

    /** Unique lookup, index {@code uq_customer_order_checkout}. */
    boolean existsByCheckoutSessionId(UUID checkoutSessionId);

    /** Unique lookup, index {@code uq_customer_order_number}. */
    Optional<CustomerOrder> findByOrderNumber(String orderNumber);

    /** Unique lookup, index {@code uq_customer_order_number}. */
    boolean existsByOrderNumber(String orderNumber);

    /** Index {@code ix_customer_order_currency_id}. */
    Page<CustomerOrder> findByCurrencyId(UUID currencyId, Pageable pageable);

    /** Index {@code ix_customer_order_currency_id}. */
    List<CustomerOrder> findByCurrencyId(UUID currencyId);

    /** Index {@code ix_customer_order_member}. */
    Page<CustomerOrder> findByMemberId(UUID memberId, Pageable pageable);

    /** Index {@code ix_customer_order_member}. */
    List<CustomerOrder> findByMemberId(UUID memberId);

    /** Index {@code ix_customer_order_shipping_method_id}. */
    Page<CustomerOrder> findByShippingMethodId(UUID shippingMethodId, Pageable pageable);

    /** Index {@code ix_customer_order_shipping_method_id}. */
    List<CustomerOrder> findByShippingMethodId(UUID shippingMethodId);

    /** Index {@code ix_customer_order_status}. */
    Page<CustomerOrder> findByStatus(OrderStatus status, Pageable pageable);

    /** Index {@code ix_customer_order_status}. */
    List<CustomerOrder> findByStatus(OrderStatus status);

    /** Index {@code ix_customer_order_store}. */
    Page<CustomerOrder> findByStoreId(UUID storeId, Pageable pageable);

    /** Index {@code ix_customer_order_store}. */
    List<CustomerOrder> findByStoreId(UUID storeId);

    /** Loads the aggregate with its owned collections in one query. */
    @EntityGraph(attributePaths = {"lines", "addresses", "discounts"})
    Optional<CustomerOrder> findWithDetailsById(UUID id);
}
