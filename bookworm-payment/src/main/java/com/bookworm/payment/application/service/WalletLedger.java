package com.bookworm.payment.application.service;

import com.bookworm.common.error.DomainException;
import com.bookworm.common.error.ErrorCode;
import com.bookworm.payment.domain.model.Wallet;
import com.bookworm.payment.domain.model.WalletTransaction;
import com.bookworm.payment.domain.model.WalletTransactionReferenceType;
import com.bookworm.payment.domain.model.WalletTransactionType;
import com.bookworm.payment.domain.repository.WalletRepository;
import com.bookworm.payment.domain.repository.WalletTransactionRepository;
import java.math.BigDecimal;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Single writer of wallet balances. Every change locks the wallet row, updates the balance and appends a
 * ledger row. A credit or debit that carries a reference id is applied once: repeating it is a no-op
 * (the ledger has a unique index on wallet, type, reference type and reference id).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WalletLedger {

    private final WalletRepository wallets;
    private final WalletTransactionRepository transactions;

    /** The member's wallet in the currency, created empty on first use, locked for update. */
    public Wallet lock(UUID memberId, UUID currencyId) {
        return wallets.lockByMemberIdAndCurrencyId(memberId, currencyId).orElseGet(() -> {
            Wallet w = new Wallet();
            w.setMemberId(memberId);
            w.setCurrencyId(currencyId);
            wallets.saveAndFlush(w);
            log.info("Wallet created for member {}", memberId);
            return wallets.lockByMemberIdAndCurrencyId(memberId, currencyId).orElseThrow();
        });
    }

    public BigDecimal available(Wallet w) {
        return w.getBalanceAmount().subtract(w.getHeldAmount());
    }

    /** @return false when the same reference was already credited */
    public boolean credit(Wallet w, BigDecimal amount, WalletTransactionReferenceType type, UUID referenceId) {
        if (alreadyApplied(w, WalletTransactionType.CREDIT, type, referenceId)) {
            return false;
        }
        w.setBalanceAmount(w.getBalanceAmount().add(amount));
        wallets.saveAndFlush(w);
        append(w, WalletTransactionType.CREDIT, amount, type, referenceId);
        return true;
    }

    /** @return false when the same reference was already debited; fails when the balance is too low */
    public boolean debit(Wallet w, BigDecimal amount, WalletTransactionReferenceType type, UUID referenceId) {
        if (alreadyApplied(w, WalletTransactionType.DEBIT, type, referenceId)) {
            return false;
        }
        if (available(w).compareTo(amount) < 0) {
            throw new DomainException(ErrorCode.WALLET_INSUFFICIENT_BALANCE);
        }
        w.setBalanceAmount(w.getBalanceAmount().subtract(amount));
        wallets.saveAndFlush(w);
        append(w, WalletTransactionType.DEBIT, amount, type, referenceId);
        return true;
    }

    private boolean alreadyApplied(Wallet w, WalletTransactionType type, WalletTransactionReferenceType ref, UUID referenceId) {
        return referenceId != null && transactions.existsByWalletIdAndTxTypeAndReferenceTypeAndReferenceId(
                w.getId(), type, ref, referenceId);
    }

    private void append(Wallet w, WalletTransactionType type, BigDecimal amount, WalletTransactionReferenceType ref,
                        UUID referenceId) {
        WalletTransaction t = new WalletTransaction();
        t.setWallet(w);
        t.setTxType(type);
        t.setAmount(amount);
        t.setReferenceType(ref);
        t.setReferenceId(referenceId);
        transactions.save(t);
    }
}
