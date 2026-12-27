package com.bookworm.promotion.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.promotion.domain.model.CouponRedemption;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code promotion.coupon_redemption}. */
public interface CouponRedemptionRepository extends BaseRepository<CouponRedemption> {

    /** Unique lookup, index {@code uq_coupon_redemption_order}. */
    Optional<CouponRedemption> findByCouponIdAndOrderId(UUID couponId, UUID orderId);

    /** Unique lookup, index {@code uq_coupon_redemption_order}. */
    boolean existsByCouponIdAndOrderId(UUID couponId, UUID orderId);

    /** Index {@code ix_coupon_redemption_member_usage}. */
    Page<CouponRedemption> findByCouponIdAndMemberId(UUID couponId, UUID memberId, Pageable pageable);

    /** Index {@code ix_coupon_redemption_member_usage}. */
    List<CouponRedemption> findByCouponIdAndMemberId(UUID couponId, UUID memberId);

    /** Index {@code ix_coupon_redemption_order_id}. */
    Page<CouponRedemption> findByOrderId(UUID orderId, Pageable pageable);

    /** Index {@code ix_coupon_redemption_order_id}. */
    List<CouponRedemption> findByOrderId(UUID orderId);

    /** Index {@code ix_coupon_redemption_stale_reserved}. */
    Page<CouponRedemption> findByReservedAtBefore(Instant reservedAt, Pageable pageable);

    /** Index {@code ix_coupon_redemption_stale_reserved}. */
    List<CouponRedemption> findByReservedAtBefore(Instant reservedAt);
}
