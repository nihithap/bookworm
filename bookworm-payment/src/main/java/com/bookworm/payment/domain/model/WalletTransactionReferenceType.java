package com.bookworm.payment.domain.model;

/** Allowed values of {@code payment.wallet_transaction.reference_type} (CHECK constraint). */
public enum WalletTransactionReferenceType {
    ORDER,
    REFUND,
    TOPUP,
    ADJUSTMENT
}
