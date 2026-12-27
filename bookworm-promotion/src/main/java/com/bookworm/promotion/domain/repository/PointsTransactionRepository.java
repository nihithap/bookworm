package com.bookworm.promotion.domain.repository;

import com.bookworm.common.persistence.AppendOnlyRepository;
import com.bookworm.promotion.domain.model.PointsTransaction;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.time.Instant;
import java.util.UUID;

/** Append-only (insert and read) persistence for {@code promotion.points_transaction}. */
public interface PointsTransactionRepository extends AppendOnlyRepository<PointsTransaction> {

    /** Index {@code ix_points_transaction_expiry}. */
    Page<PointsTransaction> findByExpiresAtBefore(Instant expiresAt, Pageable pageable);

    /** Index {@code ix_points_transaction_ledger}. */
    Page<PointsTransaction> findByGiftPointsAccountId(UUID giftPointsAccountId, Pageable pageable);

    /** Index {@code ix_points_transaction_order_id}. */
    Page<PointsTransaction> findByOrderId(UUID orderId, Pageable pageable);
}
