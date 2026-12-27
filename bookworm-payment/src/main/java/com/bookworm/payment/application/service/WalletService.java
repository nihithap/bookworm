package com.bookworm.payment.application.service;

import com.bookworm.api.mapping.CurrencyCodes;
import com.bookworm.api.model.PageOfWalletTransactionResponse;
import com.bookworm.api.model.WalletAdjustmentRequest;
import com.bookworm.api.model.WalletResponse;
import com.bookworm.api.model.WalletTransactionResponse;
import com.bookworm.common.error.DomainException;
import com.bookworm.common.error.ErrorCode;
import com.bookworm.common.persistence.Specs;
import com.bookworm.common.security.CallerPrincipal;
import com.bookworm.contracts.port.IdentityPorts.MemberProfilePort;
import com.bookworm.contracts.port.ReferenceDataPort;
import com.bookworm.contracts.port.StorePolicyPort;
import com.bookworm.payment.domain.model.Wallet;
import com.bookworm.payment.domain.model.WalletTransaction;
import com.bookworm.payment.domain.model.WalletTransactionReferenceType;
import com.bookworm.payment.domain.model.WalletTransactionType;
import com.bookworm.payment.domain.repository.WalletTransactionRepository;
import com.bookworm.payment.web.mapper.WalletTransactionMapper;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The member's wallet (WA1, WA2) and support adjustments (WA3). */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class WalletService {

    private final WalletLedger ledger;
    private final WalletTransactionRepository transactions;
    private final StorePolicyPort storePolicy;
    private final ReferenceDataPort referenceData;
    private final MemberProfilePort profiles;
    private final WalletTransactionMapper transactionMapper;
    private final PaymentAssembler assembler;
    private final CurrencyCodes currencies;

    /** WA1. The wallet is created empty the first time it is asked for. */
    public WalletResponse get(CallerPrincipal caller) {
        UUID memberId = caller.requireMember();
        return response(ledger.lock(memberId, storePolicy.defaultStorePolicy().currencyId()));
    }

    /** WA2. Newest first. {@code to} is inclusive. */
    public PageOfWalletTransactionResponse transactions(CallerPrincipal caller, WalletTransactionType type, Instant from,
                                                        Instant to, int page, int size) {
        UUID memberId = caller.requireMember();
        Wallet wallet = ledger.lock(memberId, storePolicy.defaultStorePolicy().currencyId());
        Specification<WalletTransaction> spec = Specs.<WalletTransaction>eq("wallet.id", wallet.getId());
        if (type != null) {
            spec = spec.and(Specs.eq("txType", type));
        }
        if (from != null) {
            spec = spec.and(Specs.ge("createdAt", from));
        }
        if (to != null) {
            spec = spec.and(Specs.le("createdAt", to));
        }
        Page<WalletTransaction> result = transactions.findAll(spec,
                PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), Sort.by(Sort.Direction.DESC, "createdAt")));
        return transactionMapper.toPageOfWalletTransactionResponse(result, currencies);
    }

    /**
     * WA3. A DEBIT that would take the balance below zero fails with {@code WALLET_INSUFFICIENT_BALANCE}.
     * Each adjustment is a new ledger row (no reference id), so it is never treated as a repeat.
     */
    public WalletTransactionResponse adjust(CallerPrincipal caller, WalletAdjustmentRequest request) {
        UUID memberId = request.memberId();
        if (!profiles.displayNames(List.of(memberId)).containsKey(memberId)) {
            throw DomainException.notFound("Member");
        }
        UUID currencyId = referenceData.currencyId(request.amount().currency())
                .orElseThrow(() -> new DomainException(ErrorCode.VALIDATION_FAILED, "Unknown currency"));
        BigDecimal amount = new BigDecimal(request.amount().amount()).setScale(2, RoundingMode.HALF_UP);
        Wallet wallet = ledger.lock(memberId, currencyId);
        if (wallet.getStatus() == com.bookworm.payment.domain.model.WalletStatus.FROZEN) {
            throw new DomainException(ErrorCode.WALLET_FROZEN);
        }
        if (request.type() == WalletAdjustmentRequest.Type.CREDIT) {
            ledger.credit(wallet, amount, WalletTransactionReferenceType.ADJUSTMENT, null);
        } else {
            ledger.debit(wallet, amount, WalletTransactionReferenceType.ADJUSTMENT, null);
        }
        WalletTransactionType txType = WalletTransactionType.valueOf(request.type().name());
        log.info("Wallet {} adjusted ({} {}) by {}: {}", wallet.getId(), txType, amount, caller.logId(), request.reason());
        WalletTransaction last = transactions.findAll(Specs.<WalletTransaction>eq("wallet.id", wallet.getId()),
                        PageRequest.of(0, 1, Sort.by(Sort.Direction.DESC, "createdAt"))).getContent().get(0);
        return transactionMapper.toWalletTransactionResponse(last, currencies);
    }

    private WalletResponse response(Wallet w) {
        return new WalletResponse(w.getId(), assembler.money(w.getBalanceAmount(), w.getCurrencyId()),
                assembler.money(w.getHeldAmount(), w.getCurrencyId()),
                assembler.money(ledger.available(w), w.getCurrencyId()),
                WalletResponse.Status.valueOf(w.getStatus().name()));
    }
}
