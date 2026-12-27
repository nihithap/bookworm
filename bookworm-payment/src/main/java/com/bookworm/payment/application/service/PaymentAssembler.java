package com.bookworm.payment.application.service;

import com.bookworm.api.mapping.CommonMappings;
import com.bookworm.api.mapping.CurrencyCodes;
import com.bookworm.api.model.Money;
import com.bookworm.api.model.PaymentAttemptResponse;
import com.bookworm.api.model.PaymentGatewayInfo;
import com.bookworm.api.model.PaymentResponse;
import com.bookworm.api.model.RefundResponse;
import com.bookworm.common.persistence.Specs;
import com.bookworm.payment.domain.model.Payment;
import com.bookworm.payment.domain.model.PaymentAttempt;
import com.bookworm.payment.domain.model.PaymentMethod;
import com.bookworm.payment.domain.model.PaymentStatus;
import com.bookworm.payment.domain.model.Refund;
import com.bookworm.payment.domain.model.RefundStatus;
import com.bookworm.payment.domain.model.WalletTransaction;
import com.bookworm.payment.domain.model.WalletTransactionReferenceType;
import com.bookworm.payment.domain.repository.RefundRepository;
import com.bookworm.payment.domain.repository.WalletTransactionRepository;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Builds payment and refund responses. */
@Component
@RequiredArgsConstructor
public class PaymentAssembler {

    /** Refund states that count against the refundable amount. */
    private static final Set<RefundStatus> COUNTED = EnumSet.of(RefundStatus.REQUESTED, RefundStatus.PROCESSING,
            RefundStatus.COMPLETED);

    private final CurrencyCodes currencies;
    private final RefundRepository refunds;
    private final WalletTransactionRepository walletTransactions;

    public PaymentResponse payment(Payment p) {
        UUID cur = p.getCurrencyId();
        List<PaymentAttempt> attempts = p.getAttempts().stream()
                .sorted(Comparator.comparingInt(PaymentAttempt::getAttemptNumber)).toList();
        BigDecimal completed = refunds.findAll(Specs.<Refund>eq("payment.id", p.getId())).stream()
                .filter(r -> r.getStatus() == RefundStatus.COMPLETED).map(Refund::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        PaymentGatewayInfo gateway = null;
        if (p.getStatus() == PaymentStatus.INITIATED && !attempts.isEmpty()) {
            PaymentAttempt last = attempts.get(attempts.size() - 1);
            Map<String, Object> client = new LinkedHashMap<>();
            client.put("gatewayOrderRef", last.getGatewayOrderRef());
            client.put("amount", money(p.getAmount(), cur).amount());
            client.put("currency", money(p.getAmount(), cur).currency());
            gateway = new PaymentGatewayInfo(last.getGateway().getCode(), last.getGatewayOrderRef(), null, client);
        }
        return new PaymentResponse(p.getId(), p.getOrderId(),
                com.bookworm.api.model.PaymentMethod.valueOf(p.getPaymentMethod().name()),
                com.bookworm.api.model.PaymentStatus.valueOf(p.getStatus().name()), money(p.getAmount(), cur),
                money(completed, cur), p.getCapturedAt(),
                attempts.stream().map(a -> new PaymentAttemptResponse((int) a.getAttemptNumber(), a.getStatus().name(),
                        a.getFailureCode(), a.getFailureMessage(), a.getCompletedAt())).toList(),
                gateway, p.getVersion() == null ? null : p.getVersion().intValue(), p.getCreatedAt());
    }

    public RefundResponse refund(Refund r) {
        Payment p = r.getPayment();
        boolean toWallet = walletTransactions.count(Specs.<WalletTransaction>eq("referenceId", r.getId())
                .and(Specs.eq("referenceType", WalletTransactionReferenceType.REFUND))) > 0;
        return new RefundResponse(r.getId(), r.getRefundNumber(), p.getId(), r.getReturnRequestId(),
                money(r.getAmount(), p.getCurrencyId()),
                RefundResponse.Reason.valueOf(r.getReason().name()),
                toWallet ? RefundResponse.Destination.WALLET : RefundResponse.Destination.ORIGINAL_METHOD,
                com.bookworm.api.model.RefundStatus.valueOf(r.getStatus().name()), r.getCompletedAt(), r.getCreatedAt());
    }

    /** Amount already refunded or being refunded for the payment. */
    public BigDecimal refundedOrPending(UUID paymentId) {
        return refunds.findAll(Specs.<Refund>eq("payment.id", paymentId)).stream()
                .filter(r -> COUNTED.contains(r.getStatus())).map(Refund::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public static boolean isWalletOrCod(PaymentMethod m) {
        return m == PaymentMethod.WALLET || m == PaymentMethod.COD;
    }

    public Money money(BigDecimal amount, UUID currencyId) {
        return CommonMappings.money(amount, currencyId, currencies);
    }
}
