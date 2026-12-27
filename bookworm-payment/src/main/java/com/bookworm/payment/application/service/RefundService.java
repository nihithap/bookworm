package com.bookworm.payment.application.service;

import com.bookworm.api.mapping.CurrencyCodes;
import com.bookworm.api.model.CreateRefundRequest;
import com.bookworm.api.model.RefundResponse;
import com.bookworm.common.error.DomainException;
import com.bookworm.common.error.ErrorCode;
import com.bookworm.common.event.DomainEventPublisher;
import com.bookworm.common.persistence.Specs;
import com.bookworm.common.security.CallerPrincipal;
import com.bookworm.contracts.event.Events.RefundCompleted;
import com.bookworm.contracts.port.OrderingPorts.OrderQueryPort;
import com.bookworm.contracts.port.OrderingPorts.ReturnView;
import com.bookworm.payment.application.port.PaymentGatewayClient;
import com.bookworm.payment.domain.model.Payment;
import com.bookworm.payment.domain.model.PaymentAttempt;
import com.bookworm.payment.domain.model.PaymentAttemptStatus;
import com.bookworm.payment.domain.model.PaymentMethod;
import com.bookworm.payment.domain.model.PaymentStatus;
import com.bookworm.payment.domain.model.Refund;
import com.bookworm.payment.domain.model.RefundReason;
import com.bookworm.payment.domain.model.RefundStatus;
import com.bookworm.payment.domain.model.WalletTransactionReferenceType;
import com.bookworm.payment.domain.repository.PaymentRepository;
import com.bookworm.payment.domain.repository.RefundRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Refunds (PY8 to PY10) and the automatic refund of an order that is cancelled after it was paid.
 *
 * <p>Gateway payments are refunded through the gateway to the original method. Wallet and cash-on-delivery
 * payments, and any refund asked to go to the wallet, are credited to the member's wallet. The wallet credit
 * is keyed on the refund id, so it can never be applied twice.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class RefundService {

    private static final Set<PaymentStatus> REFUNDABLE = EnumSet.of(PaymentStatus.CAPTURED, PaymentStatus.PARTIALLY_REFUNDED);
    private static final Set<PaymentStatus> HOLDING_MONEY = EnumSet.of(PaymentStatus.CAPTURED,
            PaymentStatus.PARTIALLY_REFUNDED, PaymentStatus.REFUNDED);

    private static final String NUMBER_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final RefundRepository refunds;
    private final PaymentRepository payments;
    private final OrderQueryPort orders;
    private final PaymentGatewayClient gatewayClient;
    private final WalletLedger ledger;
    private final PaymentAssembler assembler;
    private final CurrencyCodes currencies;
    private final DomainEventPublisher events;

    // ------------------------------------------------------------------ PY8

    public RefundResponse create(UUID paymentId, CreateRefundRequest request, String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 64) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "Idempotency-Key is required (at most 64 characters)");
        }
        var replay = refunds.findByIdempotencyKey(idempotencyKey);
        if (replay.isPresent()) {
            if (!replay.get().getPayment().getId().equals(paymentId)) {
                throw new DomainException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
            }
            log.info("Refund {} replayed", replay.get().getId());
            return assembler.refund(replay.get());
        }
        Payment p = payments.lockById(paymentId).orElseThrow(() -> DomainException.notFound("Payment"));
        if (!REFUNDABLE.contains(p.getStatus())) {
            throw new DomainException(ErrorCode.PAYMENT_NOT_REFUNDABLE);
        }
        if (!currencies.codeOf(p.getCurrencyId()).equals(request.amount().currency())) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "Refund currency differs from the payment currency");
        }
        BigDecimal amount = new BigDecimal(request.amount().amount()).setScale(2, RoundingMode.HALF_UP);
        RefundReason reason = RefundReason.valueOf(request.reason().name());
        if (request.returnRequestId() != null) {
            ReturnView ret = orders.findReturn(request.returnRequestId())
                    .orElseThrow(() -> new DomainException(ErrorCode.REFUND_RETURN_MISMATCH));
            if (!ret.orderId().equals(p.getOrderId())) {
                throw new DomainException(ErrorCode.REFUND_RETURN_MISMATCH);
            }
        } else if (reason == RefundReason.RETURN) {
            throw new DomainException(ErrorCode.REFUND_RETURN_MISMATCH);
        }
        if (amount.add(assembler.refundedOrPending(paymentId)).compareTo(p.getAmount()) > 0) {
            throw new DomainException(ErrorCode.REFUND_EXCEEDS_CAPTURED);
        }
        boolean toWallet = request.destination() == CreateRefundRequest.Destination.WALLET;
        Refund r = execute(p, amount, reason, request.returnRequestId(), toWallet, idempotencyKey, false);
        return assembler.refund(r);
    }

    // ------------------------------------------------------------------ PY9, PY10

    @Transactional(readOnly = true)
    public List<RefundResponse> listForPayment(CallerPrincipal caller, UUID paymentId) {
        Payment payment = payments.findById(paymentId).orElseThrow(() -> DomainException.notFound("Payment"));
        requireVisible(caller, payment);
        return refunds.findAll(Specs.<Refund>eq("payment.id", paymentId), Sort.by("createdAt")).stream()
                .map(assembler::refund).toList();
    }

    @Transactional(readOnly = true)
    public RefundResponse get(CallerPrincipal caller, UUID refundId) {
        Refund refund = refunds.findById(refundId).orElseThrow(() -> DomainException.notFound("Refund"));
        requireVisible(caller, refund.getPayment());
        return assembler.refund(refund);
    }

    /** The member who paid and SUPPORT see refunds; everyone else gets 404. */
    private static void requireVisible(CallerPrincipal caller, Payment payment) {
        boolean support = caller.isSystem() || caller.hasRole("SUPPORT");
        if (!support && !(caller.isMember() && payment.getMemberId().equals(caller.memberId()))) {
            throw DomainException.notFound("Payment");
        }
    }

    // ------------------------------------------------------------------ automatic refund

    /**
     * Refunds whatever is still refundable on each captured payment of a cancelled order. A gateway failure
     * leaves the refund FAILED for support to follow up; it never fails the cancellation.
     */
    public void refundCancelledOrder(UUID orderId) {
        for (Payment p : payments.findByOrderId(orderId)) {
            if (!REFUNDABLE.contains(p.getStatus())) {
                continue;
            }
            String key = "auto:" + p.getId();
            if (refunds.existsByIdempotencyKey(key)) {
                continue;
            }
            Payment locked = payments.lockById(p.getId()).orElseThrow();
            BigDecimal left = locked.getAmount().subtract(assembler.refundedOrPending(locked.getId()));
            if (left.signum() <= 0) {
                continue;
            }
            execute(locked, left, RefundReason.ORDER_CANCELLED, null, false, key, true);
        }
    }

    // ------------------------------------------------------------------ core

    private Refund execute(Payment p, BigDecimal amount, RefundReason reason, UUID returnRequestId, boolean toWallet,
                           String key, boolean tolerateGatewayFailure) {
        Refund r = new Refund();
        r.setPayment(p);
        r.setRefundNumber(refundNumber());
        r.setReturnRequestId(returnRequestId);
        r.setAmount(amount);
        r.setReason(reason);
        r.setIdempotencyKey(key);
        r.setStatus(RefundStatus.PROCESSING);
        refunds.saveAndFlush(r);

        boolean viaWallet = toWallet || PaymentAssembler.isWalletOrCod(p.getPaymentMethod());
        if (viaWallet) {
            ledger.credit(ledger.lock(p.getMemberId(), p.getCurrencyId()), amount, WalletTransactionReferenceType.REFUND,
                    r.getId());
        } else {
            PaymentAttempt a = p.getAttempts().stream().filter(x -> x.getStatus() == PaymentAttemptStatus.CAPTURED)
                    .max(Comparator.comparingInt(PaymentAttempt::getAttemptNumber)).orElse(null);
            if (a == null) {
                throw new DomainException(ErrorCode.PAYMENT_NOT_REFUNDABLE);
            }
            try {
                r.setGatewayRefundRef(gatewayClient.refund(a.getGatewayPaymentRef(), amount, key));
            } catch (DomainException e) {
                throw e;
            } catch (RuntimeException e) {
                log.error("Gateway refund failed for payment {}", p.getId(), e);
                if (!tolerateGatewayFailure) {
                    throw new DomainException(ErrorCode.PAYMENT_GATEWAY_UNAVAILABLE);
                }
                r.setStatus(RefundStatus.FAILED);
                refunds.saveAndFlush(r);
                return r;
            }
        }
        r.setStatus(RefundStatus.COMPLETED);
        r.setCompletedAt(Instant.now());
        refunds.saveAndFlush(r);

        BigDecimal refunded = completedTotal(List.of(p.getId()));
        p.setStatus(refunded.compareTo(p.getAmount()) >= 0 ? PaymentStatus.REFUNDED : PaymentStatus.PARTIALLY_REFUNDED);
        payments.saveAndFlush(p);
        log.info("Refund {} of {} completed for payment {} ({})", r.getId(), amount, p.getId(), viaWallet ? "wallet" : "gateway");
        events.publish(new RefundCompleted(r.getId(), p.getId(), p.getOrderId(), returnRequestId, amount,
                coversEverythingCaptured(p.getOrderId())));
        return r;
    }

    private boolean coversEverythingCaptured(UUID orderId) {
        List<Payment> holding = payments.findByOrderId(orderId).stream().filter(x -> HOLDING_MONEY.contains(x.getStatus())).toList();
        BigDecimal captured = holding.stream().map(Payment::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        return captured.signum() > 0
                && completedTotal(holding.stream().map(Payment::getId).toList()).compareTo(captured) >= 0;
    }

    private BigDecimal completedTotal(List<UUID> paymentIds) {
        return refunds.findAll(Specs.<Refund>in("payment.id", paymentIds)).stream()
                .filter(x -> x.getStatus() == RefundStatus.COMPLETED).map(Refund::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static String refundNumber() {
        StringBuilder sb = new StringBuilder("RF-").append(LocalDate.now(ZoneOffset.UTC).format(DateTimeFormatter.BASIC_ISO_DATE)).append('-');
        for (int i = 0; i < 6; i++) {
            sb.append(NUMBER_ALPHABET.charAt(RANDOM.nextInt(NUMBER_ALPHABET.length())));
        }
        return sb.toString();
    }
}
