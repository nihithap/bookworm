package com.bookworm.ordering.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.ordering.domain.model.CheckoutSession;
import com.bookworm.ordering.domain.model.CheckoutStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code ordering.checkout_session}. */
public interface CheckoutSessionRepository extends BaseRepository<CheckoutSession> {

    /** Loads the row with {@code SELECT ... FOR UPDATE}; waits for a competing lock holder (bound the wait with PostgreSQL {@code lock_timeout}). Call inside a transaction. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from CheckoutSession e where e.id = :id")
    Optional<CheckoutSession> lockById(@Param("id") UUID id);

    /** Sessions past their expiry that are not in a terminal status, for the expiry sweep. */
    Page<CheckoutSession> findByStatusNotInAndExpiresAtBefore(Collection<CheckoutStatus> statuses, Instant threshold, Pageable pageable);

    /** Index {@code ix_checkout_session_coupon_id}. */
    Page<CheckoutSession> findByCouponId(UUID couponId, Pageable pageable);

    /** Index {@code ix_checkout_session_coupon_id}. */
    List<CheckoutSession> findByCouponId(UUID couponId);

    /** Index {@code ix_checkout_session_currency_id}. */
    Page<CheckoutSession> findByCurrencyId(UUID currencyId, Pageable pageable);

    /** Index {@code ix_checkout_session_currency_id}. */
    List<CheckoutSession> findByCurrencyId(UUID currencyId);

    /** Index {@code ix_checkout_session_expiry}. */
    Page<CheckoutSession> findByExpiresAtBefore(Instant expiresAt, Pageable pageable);

    /** Index {@code ix_checkout_session_expiry}. */
    List<CheckoutSession> findByExpiresAtBefore(Instant expiresAt);

    /** Index {@code ix_checkout_session_member_id}. */
    Page<CheckoutSession> findByMemberId(UUID memberId, Pageable pageable);

    /** Index {@code ix_checkout_session_member_id}. */
    List<CheckoutSession> findByMemberId(UUID memberId);

    /** Index {@code ix_checkout_session_store_id}. */
    Page<CheckoutSession> findByStoreId(UUID storeId, Pageable pageable);

    /** Index {@code ix_checkout_session_store_id}. */
    List<CheckoutSession> findByStoreId(UUID storeId);

    /** Index {@code uq_checkout_session_open_cart}. */
    Page<CheckoutSession> findByCartId(UUID cartId, Pageable pageable);

    /** Index {@code uq_checkout_session_open_cart}. */
    List<CheckoutSession> findByCartId(UUID cartId);

    /** Loads the aggregate with its owned collections in one query. */
    @EntityGraph(attributePaths = {"lines"})
    Optional<CheckoutSession> findWithDetailsById(UUID id);
}
