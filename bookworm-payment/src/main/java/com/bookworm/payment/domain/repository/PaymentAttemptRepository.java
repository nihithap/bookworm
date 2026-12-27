package com.bookworm.payment.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.payment.domain.model.PaymentAttempt;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code payment.payment_attempt}. */
public interface PaymentAttemptRepository extends BaseRepository<PaymentAttempt> {

    /** Unique lookup, index {@code uq_payment_attempt_gateway_ref}. */
    Optional<PaymentAttempt> findByGatewayIdAndGatewayPaymentRef(UUID gatewayId, String gatewayPaymentRef);

    /** Unique lookup, index {@code uq_payment_attempt_gateway_ref}. */
    boolean existsByGatewayIdAndGatewayPaymentRef(UUID gatewayId, String gatewayPaymentRef);

    /** Unique lookup, index {@code uq_payment_attempt_number}. */
    Optional<PaymentAttempt> findByPaymentIdAndAttemptNumber(UUID paymentId, Short attemptNumber);

    /** Unique lookup, index {@code uq_payment_attempt_number}. */
    boolean existsByPaymentIdAndAttemptNumber(UUID paymentId, Short attemptNumber);

    /** Index {@code ix_payment_attempt_gateway_id}. */
    Page<PaymentAttempt> findByGatewayId(UUID gatewayId, Pageable pageable);

    /** Index {@code ix_payment_attempt_gateway_id}. */
    List<PaymentAttempt> findByGatewayId(UUID gatewayId);
}
