package com.bookworm.promotion.domain.model;

/** Allowed values of {@code promotion.points_transaction.tx_type} (CHECK constraint). */
public enum PointsTransactionType {
    EARN,
    RESERVE,
    RELEASE,
    REDEEM,
    EXPIRE,
    ADJUST
}
