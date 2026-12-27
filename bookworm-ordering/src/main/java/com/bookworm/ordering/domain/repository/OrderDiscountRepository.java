package com.bookworm.ordering.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.ordering.domain.model.OrderDiscount;
import com.bookworm.ordering.domain.model.OrderDiscountType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code ordering.order_discount}. */
public interface OrderDiscountRepository extends BaseRepository<OrderDiscount> {

    /** Unique lookup, index {@code uq_order_discount_type}. */
    Optional<OrderDiscount> findByCustomerOrderIdAndDiscountType(UUID customerOrderId, OrderDiscountType discountType);

    /** Unique lookup, index {@code uq_order_discount_type}. */
    boolean existsByCustomerOrderIdAndDiscountType(UUID customerOrderId, OrderDiscountType discountType);

    /** Index {@code ix_order_discount_redemption_id}. */
    Page<OrderDiscount> findByCouponRedemptionId(UUID couponRedemptionId, Pageable pageable);

    /** Index {@code ix_order_discount_redemption_id}. */
    List<OrderDiscount> findByCouponRedemptionId(UUID couponRedemptionId);
}
