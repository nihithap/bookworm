package com.bookworm.payment.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.payment.domain.model.Payment;
import com.bookworm.payment.domain.model.PaymentStatus;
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

/** Soft-deletable persistence for {@code payment.payment}. */
public interface PaymentRepository extends BaseRepository<Payment> {

    /** Loads the row with {@code SELECT ... FOR UPDATE}; waits for a competing lock holder (bound the wait with PostgreSQL {@code lock_timeout}). Call inside a transaction. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from Payment e where e.id = :id")
    Optional<Payment> lockById(@Param("id") UUID id);

    /** Unique lookup, index {@code uq_payment_idempotency_key}. */
    Optional<Payment> findByIdempotencyKey(String idempotencyKey);

    /** Unique lookup, index {@code uq_payment_idempotency_key}. */
    boolean existsByIdempotencyKey(String idempotencyKey);

    /** Index {@code ix_payment_currency_id}. */
    Page<Payment> findByCurrencyId(UUID currencyId, Pageable pageable);

    /** Index {@code ix_payment_currency_id}. */
    List<Payment> findByCurrencyId(UUID currencyId);

    /** Index {@code ix_payment_member_history}. */
    Page<Payment> findByMemberId(UUID memberId, Pageable pageable);

    /** Index {@code ix_payment_member_history}. */
    List<Payment> findByMemberId(UUID memberId);

    /** Index {@code ix_payment_order_id}. */
    Page<Payment> findByOrderId(UUID orderId, Pageable pageable);

    /** Index {@code ix_payment_order_id}. */
    List<Payment> findByOrderId(UUID orderId);

    /** Index {@code ix_payment_reconcile}. */
    Page<Payment> findByStatus(PaymentStatus status, Pageable pageable);

    /** Index {@code ix_payment_reconcile}. */
    List<Payment> findByStatus(PaymentStatus status);

    /** Loads the aggregate with its owned collections in one query. */
    @EntityGraph(attributePaths = {"attempts"})
    Optional<Payment> findWithDetailsById(UUID id);
}
