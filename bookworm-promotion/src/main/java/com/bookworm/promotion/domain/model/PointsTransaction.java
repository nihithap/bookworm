package com.bookworm.promotion.domain.model;

import com.bookworm.common.persistence.AppendOnlyEntity;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Immutable;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Maps {@code promotion.points_transaction}. */
@Entity
@Table(name = "points_transaction", schema = "promotion")
@Immutable
@Setter
@Getter
@NoArgsConstructor
public class PointsTransaction extends AppendOnlyEntity {

    /** FK gift_points_account_id to promotion.gift_points_account. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "gift_points_account_id", nullable = false)
    private GiftPointsAccount giftPointsAccount;

    @Enumerated(EnumType.STRING)
    @Column(name = "tx_type", nullable = false, length = 10)
    private PointsTransactionType txType;

    @Column(name = "points", nullable = false)
    private int points;

    /** Logical reference (ordering.customer_order); no database FK. */
    @Column(name = "order_id")
    private UUID orderId;

    @Column(name = "expires_at")
    private Instant expiresAt;
}
