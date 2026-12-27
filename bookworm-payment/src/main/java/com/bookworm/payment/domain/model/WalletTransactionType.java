package com.bookworm.payment.domain.model;

/** Allowed values of {@code payment.wallet_transaction.tx_type} (CHECK constraint). */
public enum WalletTransactionType {
    CREDIT,
    DEBIT,
    HOLD,
    RELEASE
}
