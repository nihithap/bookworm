package com.bookworm.promotion.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.promotion.domain.model.CouponCategory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code promotion.coupon_category}. */
public interface CouponCategoryRepository extends BaseRepository<CouponCategory> {

    /** Unique lookup, index {@code uq_coupon_category}. */
    Optional<CouponCategory> findByCouponIdAndCategoryId(UUID couponId, UUID categoryId);

    /** Unique lookup, index {@code uq_coupon_category}. */
    boolean existsByCouponIdAndCategoryId(UUID couponId, UUID categoryId);

    /** Index {@code ix_coupon_category_category_id}. */
    Page<CouponCategory> findByCategoryId(UUID categoryId, Pageable pageable);

    /** Index {@code ix_coupon_category_category_id}. */
    List<CouponCategory> findByCategoryId(UUID categoryId);
}
