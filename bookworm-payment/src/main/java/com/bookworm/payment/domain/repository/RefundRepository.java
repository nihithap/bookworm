package com.bookworm.payment.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.payment.domain.model.Refund;
import com.bookworm.payment.domain.model.RefundStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code payment.refund}. */
public interface RefundRepository extends BaseRepository<Refund> {

    /** Unique lookup, index {@code uq_refund_idempotency_key}. */
    Optional<Refund> findByIdempotencyKey(String idempotencyKey);

    /** Unique lookup, index {@code uq_refund_idempotency_key}. */
    boolean existsByIdempotencyKey(String idempotencyKey);

    /** Unique lookup, index {@code uq_refund_number}. */
    Optional<Refund> findByRefundNumber(String refundNumber);

    /** Unique lookup, index {@code uq_refund_number}. */
    boolean existsByRefundNumber(String refundNumber);

    /** Index {@code ix_refund_payment_status}. */
    Page<Refund> findByPaymentIdAndStatus(UUID paymentId, RefundStatus status, Pageable pageable);

    /** Index {@code ix_refund_payment_status}. */
    List<Refund> findByPaymentIdAndStatus(UUID paymentId, RefundStatus status);

    /** Index {@code ix_refund_return_request_id}. */
    Page<Refund> findByReturnRequestId(UUID returnRequestId, Pageable pageable);

    /** Index {@code ix_refund_return_request_id}. */
    List<Refund> findByReturnRequestId(UUID returnRequestId);
}
