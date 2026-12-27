package com.bookworm.promotion.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.promotion.domain.model.Coupon;
import com.bookworm.promotion.domain.model.CouponStatus;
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

/** Soft-deletable persistence for {@code promotion.coupon}. */
public interface CouponRepository extends BaseRepository<Coupon> {

    /** Loads the row with {@code SELECT ... FOR UPDATE}; waits for a competing lock holder (bound the wait with PostgreSQL {@code lock_timeout}). Call inside a transaction. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from Coupon e where e.id = :id")
    Optional<Coupon> lockById(@Param("id") UUID id);

    /** Coupon lookup by code, ignoring case. */
    Optional<Coupon> findByCodeIgnoreCase(String code);

    /** Unique lookup, index {@code uq_coupon_code}. */
    Optional<Coupon> findByCode(String code);

    /** Unique lookup, index {@code uq_coupon_code}. */
    boolean existsByCode(String code);

    /** Index {@code ix_coupon_active_window}. */
    Page<Coupon> findByStatus(CouponStatus status, Pageable pageable);

    /** Index {@code ix_coupon_active_window}. */
    List<Coupon> findByStatus(CouponStatus status);

    /** Index {@code ix_coupon_currency_id}. */
    Page<Coupon> findByCurrencyId(UUID currencyId, Pageable pageable);

    /** Index {@code ix_coupon_currency_id}. */
    List<Coupon> findByCurrencyId(UUID currencyId);

    /** Index {@code ix_coupon_store_id}. */
    Page<Coupon> findByStoreId(UUID storeId, Pageable pageable);

    /** Index {@code ix_coupon_store_id}. */
    List<Coupon> findByStoreId(UUID storeId);

    /** Loads the aggregate with its owned collections in one query. */
    @EntityGraph(attributePaths = {"categories"})
    Optional<Coupon> findWithDetailsById(UUID id);
}
