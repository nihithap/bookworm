package com.bookworm.payment.domain.repository;

import com.bookworm.common.persistence.AppendOnlyRepository;
import com.bookworm.payment.domain.model.WalletTransaction;
import com.bookworm.payment.domain.model.WalletTransactionReferenceType;
import com.bookworm.payment.domain.model.WalletTransactionType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.Optional;
import java.util.UUID;

/** Append-only (insert and read) persistence for {@code payment.wallet_transaction}. */
public interface WalletTransactionRepository extends AppendOnlyRepository<WalletTransaction> {

    /** Unique lookup, index {@code uq_wallet_transaction_idempotency}. */
    Optional<WalletTransaction> findByWalletIdAndTxTypeAndReferenceTypeAndReferenceId(UUID walletId, WalletTransactionType txType, WalletTransactionReferenceType referenceType, UUID referenceId);

    /** Unique lookup, index {@code uq_wallet_transaction_idempotency}. */
    boolean existsByWalletIdAndTxTypeAndReferenceTypeAndReferenceId(UUID walletId, WalletTransactionType txType, WalletTransactionReferenceType referenceType, UUID referenceId);

    /** Index {@code ix_wallet_transaction_statement}. */
    Page<WalletTransaction> findByWalletId(UUID walletId, Pageable pageable);
}
