package com.bookworm.payment.application.service;

import com.bookworm.api.model.ConfirmPaymentRequest;
import com.bookworm.api.model.InitiatePaymentRequest;
import com.bookworm.api.model.PaymentInitiationResponse;
import com.bookworm.api.model.PaymentMethodResponse;
import com.bookworm.api.model.PaymentResponse;
import com.bookworm.common.error.DomainException;
import com.bookworm.common.error.ErrorCode;
import com.bookworm.common.event.DomainEventPublisher;
import com.bookworm.common.model.ActiveStatus;
import com.bookworm.common.persistence.Specs;
import com.bookworm.common.security.CallerPrincipal;
import com.bookworm.common.persistence.Versions;
import com.bookworm.contracts.event.Events.PaymentCaptured;
import com.bookworm.contracts.event.Events.PaymentFailed;
import com.bookworm.contracts.event.Events.PaymentInitiated;
import com.bookworm.contracts.port.OrderingPorts.OrderQueryPort;
import com.bookworm.contracts.port.OrderingPorts.OrderView;
import com.bookworm.contracts.port.StorePolicyPort;
import com.bookworm.contracts.port.StorePolicyPort.PolicyView;
import com.bookworm.payment.application.port.PaymentGatewayClient;
import com.bookworm.payment.config.PaymentProperties;
import com.bookworm.payment.domain.model.Gateway;
import com.bookworm.payment.domain.model.GatewayEvent;
import com.bookworm.payment.domain.model.GatewayEventProcessingStatus;
import com.bookworm.payment.domain.model.Payment;
import com.bookworm.payment.domain.model.PaymentAttempt;
import com.bookworm.payment.domain.model.PaymentAttemptStatus;
import com.bookworm.payment.domain.model.PaymentMethod;
import com.bookworm.payment.domain.model.PaymentStatus;
import com.bookworm.payment.domain.model.Wallet;
import com.bookworm.payment.domain.model.WalletStatus;
import com.bookworm.payment.domain.model.WalletTransactionReferenceType;
import com.bookworm.payment.domain.repository.GatewayEventRepository;
import com.bookworm.payment.domain.repository.GatewayRepository;
import com.bookworm.payment.domain.repository.PaymentAttemptRepository;
import com.bookworm.payment.domain.repository.PaymentRepository;
import com.bookworm.payment.domain.repository.WalletRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Payments (PY1 to PY7).
 *
 * <p>One payment is one amount collected with one method. Paying with {@code walletAmount} creates a WALLET
 * payment that is captured at once, plus a second payment for the rest. The order is confirmed (by the
 * ordering module, on {@code PaymentCaptured}) when the captured payments cover its total. CARD, UPI and
 * NET_BANKING go through {@link PaymentGatewayClient}; the client confirms (PY5) or the gateway calls the
 * webhook (PY7). Both paths are idempotent. COD payments are AUTHORISED at once (the order is confirmed) and
 * CAPTURED when the order is fully delivered.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class PaymentService {
    private static final Set<String> PAYABLE_ORDER = Set.of("CREATED", "PAYMENT_PENDING", "PAYMENT_FAILED");
    private static final Set<PaymentStatus> SETTLED = EnumSet.of(PaymentStatus.AUTHORISED, PaymentStatus.CAPTURED,
            PaymentStatus.PARTIALLY_REFUNDED, PaymentStatus.REFUNDED);

    private final PaymentRepository payments;
    private final PaymentAttemptRepository attempts;
    private final GatewayRepository gateways;
    private final GatewayEventRepository gatewayEvents;
    private final WalletRepository wallets;
    private final OrderQueryPort orders;
    private final StorePolicyPort storePolicy;
    private final PaymentGatewayClient gatewayClient;
    private final PaymentProperties properties;
    private final WalletLedger ledger;
    private final PaymentAssembler assembler;
    private final com.bookworm.api.mapping.CurrencyCodes currencies;
    private final DomainEventPublisher events;

    // ------------------------------------------------------------------ PY1

    @Transactional(readOnly = true)
    public List<PaymentMethodResponse> methods(CallerPrincipal caller, UUID orderId) {
        UUID memberId = caller.requireMember();
        PolicyView policy = storePolicy.defaultStorePolicy();
        boolean digital = orderId != null && ownedOrder(memberId, orderId).lines().stream().anyMatch(l -> l.digital());
        Wallet wallet = wallets.findByMemberIdAndCurrencyId(memberId, policy.currencyId()).orElse(null);
        BigDecimal available = wallet == null ? BigDecimal.ZERO : ledger.available(wallet);
        List<PaymentMethodResponse> result = new ArrayList<>();
        for (com.bookworm.api.model.PaymentMethod m : com.bookworm.api.model.PaymentMethod.values()) {
            boolean enabled = true;
            String why = null;
            if (m == com.bookworm.api.model.PaymentMethod.COD) {
                if (!policy.codAllowed()) {
                    enabled = false;
                    why = "Cash on delivery is not offered by this store";
                } else if (digital) {
                    enabled = false;
                    why = "Cash on delivery is not available for eBooks";
                }
            } else if (m == com.bookworm.api.model.PaymentMethod.WALLET) {
                if (wallet != null && wallet.getStatus() == WalletStatus.FROZEN) {
                    enabled = false;
                    why = "Wallet is frozen";
                } else if (available.signum() <= 0) {
                    enabled = false;
                    why = "Wallet has no balance";
                }
            }
            result.add(new PaymentMethodResponse(m, enabled, why, assembler.money(available, policy.currencyId())));
        }
        return result;
    }

    // ------------------------------------------------------------------ PY2

    public PaymentInitiationResponse initiate(CallerPrincipal caller, UUID orderId, InitiatePaymentRequest request,
                                              String idempotencyKey) {
        UUID memberId = caller.requireMember();
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 56) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "Idempotency-Key is required (at most 56 characters)");
        }
        OrderView order = ownedOrder(memberId, orderId);

        var replay = payments.findByIdempotencyKey(idempotencyKey)
                .or(() -> payments.findByIdempotencyKey(idempotencyKey + ":w"));
        if (replay.isPresent()) {
            if (!replay.get().getOrderId().equals(orderId) || !replay.get().getMemberId().equals(memberId)) {
                throw new DomainException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
            }
            log.info("Payment initiation replayed for order {}", orderId);
            return initiationResponse(order);
        }

        if (!PAYABLE_ORDER.contains(order.status())) {
            throw new DomainException(ErrorCode.PAYMENT_ORDER_NOT_PAYABLE);
        }
        List<Payment> existing = payments.findByOrderId(orderId);
        if (existing.stream().anyMatch(p -> p.getStatus() == PaymentStatus.INITIATED)) {
            throw new DomainException(ErrorCode.PAYMENT_ALREADY_IN_PROGRESS);
        }
        BigDecimal due = order.grandTotalAmount().subtract(settled(existing)).setScale(2, RoundingMode.HALF_UP);
        if (due.signum() <= 0) {
            throw new DomainException(ErrorCode.PAYMENT_ORDER_NOT_PAYABLE);
        }
        PaymentMethod method = PaymentMethod.valueOf(request.method().name());
        PolicyView policy = storePolicy.forStore(order.storeId());
        BigDecimal walletAmount = walletAmount(request, order, method, due);
        BigDecimal rest = due.subtract(walletAmount);
        if (method == PaymentMethod.COD
                && (!policy.codAllowed() || order.lines().stream().anyMatch(l -> l.digital()))) {
            throw new DomainException(ErrorCode.PAYMENT_METHOD_NOT_ALLOWED);
        }

        if (walletAmount.signum() > 0) {
            Wallet wallet = ledger.lock(memberId, order.currencyId());
            if (wallet.getStatus() == WalletStatus.FROZEN) {
                throw new DomainException(ErrorCode.PAYMENT_WALLET_FROZEN);
            }
            if (ledger.available(wallet).compareTo(walletAmount) < 0) {
                throw new DomainException(ErrorCode.PAYMENT_WALLET_INSUFFICIENT_BALANCE);
            }
            Payment wp = newPayment(order, PaymentMethod.WALLET, walletAmount, rest.signum() > 0 ? idempotencyKey + ":w" : idempotencyKey);
            ledger.debit(wallet, walletAmount, WalletTransactionReferenceType.ORDER, wp.getId());
            wp.setStatus(PaymentStatus.CAPTURED);
            wp.setCapturedAt(Instant.now());
            payments.saveAndFlush(wp);
            log.info("Wallet payment {} captured for order {}", wp.getId(), orderId);
            events.publish(new PaymentCaptured(wp.getId(), orderId, walletAmount, false));
        }
        if (rest.signum() > 0) {
            Payment p = newPayment(order, method, rest, idempotencyKey);
            if (method == PaymentMethod.COD) {
                p.setStatus(PaymentStatus.AUTHORISED);
                payments.saveAndFlush(p);
                log.info("COD payment {} accepted for order {}", p.getId(), orderId);
                events.publish(new PaymentCaptured(p.getId(), orderId, rest, true));
            } else {
                PaymentAttempt a = new PaymentAttempt();
                a.setGateway(gatewayRow());
                a.setAttemptNumber((short) 1);
                a.setGatewayOrderRef(gatewayClient.createOrder(p.getId().toString(), rest,
                        currencies.codeOf(order.currencyId())));
                a.setStatus(PaymentAttemptStatus.INITIATED);
                p.addPaymentAttempt(a);
                payments.saveAndFlush(p);
                log.info("Payment {} initiated for order {} via {}", p.getId(), orderId, a.getGateway().getCode());
                events.publish(new PaymentInitiated(p.getId(), orderId));
            }
        }
        return initiationResponse(order);
    }

    private BigDecimal walletAmount(InitiatePaymentRequest request, OrderView order, PaymentMethod method, BigDecimal due) {
        BigDecimal requested = null;
        if (request.walletAmount() != null) {
            if (!currencies.codeOf(order.currencyId()).equals(request.walletAmount().currency())) {
                throw new DomainException(ErrorCode.PAYMENT_WALLET_AMOUNT_INVALID);
            }
            requested = new BigDecimal(request.walletAmount().amount()).setScale(2, RoundingMode.HALF_UP);
        }
        if (method == PaymentMethod.WALLET) {
            if (requested != null && requested.compareTo(due) != 0) {
                throw new DomainException(ErrorCode.PAYMENT_WALLET_AMOUNT_INVALID);
            }
            return due;
        }
        if (requested == null) {
            return BigDecimal.ZERO;
        }
        if (method == PaymentMethod.COD || requested.signum() <= 0 || requested.compareTo(due) > 0) {
            throw new DomainException(ErrorCode.PAYMENT_WALLET_AMOUNT_INVALID);
        }
        return requested;
    }

    private Payment newPayment(OrderView order, PaymentMethod method, BigDecimal amount, String key) {
        Payment p = new Payment();
        p.setOrderId(order.orderId());
        p.setMemberId(order.memberId());
        p.setCurrencyId(order.currencyId());
        p.setAmount(amount);
        p.setPaymentMethod(method);
        p.setStatus(PaymentStatus.INITIATED);
        p.setIdempotencyKey(key);
        return payments.saveAndFlush(p);
    }

    private PaymentInitiationResponse initiationResponse(OrderView order) {
        List<Payment> all = payments.findByOrderId(order.orderId());
        BigDecimal remaining = order.grandTotalAmount().subtract(settled(all)).max(BigDecimal.ZERO);
        return new PaymentInitiationResponse(order.orderId(), assembler.money(remaining, order.currencyId()),
                sorted(all).stream().map(assembler::payment).toList());
    }

    private static BigDecimal settled(List<Payment> list) {
        return list.stream().filter(p -> SETTLED.contains(p.getStatus())).map(Payment::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static List<Payment> sorted(List<Payment> list) {
        return list.stream().sorted(Comparator.comparing(Payment::getCreatedAt)).toList();
    }

    // ------------------------------------------------------------------ PY3, PY4

    @Transactional(readOnly = true)
    public List<PaymentResponse> listForOrder(CallerPrincipal caller, UUID orderId) {
        OrderView order = orders.findOrder(orderId).orElseThrow(() -> DomainException.notFound("Order"));
        if (!isSupport(caller) && !(caller.isMember() && order.memberId().equals(caller.memberId()))) {
            throw DomainException.notFound("Order");
        }
        return sorted(payments.findByOrderId(orderId)).stream().map(assembler::payment).toList();
    }

    @Transactional(readOnly = true)
    public PaymentResponse get(CallerPrincipal caller, UUID paymentId) {
        return assembler.payment(visible(caller, paymentId));
    }

    // ------------------------------------------------------------------ PY5

    public PaymentResponse confirm(CallerPrincipal caller, UUID paymentId, ConfirmPaymentRequest request) {
        UUID memberId = caller.requireMember();
        Payment p = payments.lockById(paymentId).filter(x -> x.getMemberId().equals(memberId))
                .orElseThrow(() -> DomainException.notFound("Payment"));
        if (p.getStatus() == PaymentStatus.CAPTURED) {
            return assembler.payment(p);
        }
        if (p.getStatus() != PaymentStatus.INITIATED) {
            throw new DomainException(ErrorCode.PAYMENT_INVALID_STATE);
        }
        PaymentAttempt a = latestAttempt(p);
        if (a == null || !a.getGatewayOrderRef().equals(request.gatewayOrderRef())) {
            throw new DomainException(ErrorCode.PAYMENT_SIGNATURE_INVALID);
        }
        if (!gatewayClient.verifyConfirmation(request.gatewayOrderRef(), request.gatewayPaymentRef(), request.signature())) {
            log.warn("Payment {} confirmation rejected: bad signature", paymentId);
            throw new DomainException(ErrorCode.PAYMENT_SIGNATURE_INVALID);
        }
        capture(p, a, request.gatewayPaymentRef());
        return assembler.payment(p);
    }

    // ------------------------------------------------------------------ PY6

    public PaymentResponse cancel(CallerPrincipal caller, UUID paymentId, Long expectedVersion) {
        Payment p = payments.lockById(paymentId).orElseThrow(() -> DomainException.notFound("Payment"));
        Versions.check(p, expectedVersion);
        if (p.getStatus() != PaymentStatus.INITIATED && p.getStatus() != PaymentStatus.AUTHORISED) {
            throw new DomainException(ErrorCode.PAYMENT_INVALID_STATE);
        }
        closeOpen(p);
        events.publish(new PaymentFailed(p.getId(), p.getOrderId(), "Payment cancelled"));
        log.info("Payment {} cancelled by {}", paymentId, caller.logId());
        return assembler.payment(p);
    }

    /** Cancels every unfinished payment of an order that was cancelled. No events: the order is already closed. */
    public void cancelOpenPayments(UUID orderId) {
        for (Payment p : payments.findByOrderId(orderId)) {
            if (p.getStatus() == PaymentStatus.INITIATED || p.getStatus() == PaymentStatus.AUTHORISED) {
                closeOpen(p);
            }
        }
    }

    /** COD cash is collected when the last shipment is delivered. */
    public void captureCashOnDelivery(UUID orderId) {
        for (Payment p : payments.findByOrderId(orderId)) {
            if (p.getPaymentMethod() == PaymentMethod.COD && p.getStatus() == PaymentStatus.AUTHORISED) {
                p.setStatus(PaymentStatus.CAPTURED);
                p.setCapturedAt(Instant.now());
                payments.saveAndFlush(p);
                log.info("COD payment {} collected", p.getId());
            }
        }
    }

    private void closeOpen(Payment p) {
        PaymentAttempt a = latestAttempt(p);
        if (a != null && a.getStatus() == PaymentAttemptStatus.INITIATED) {
            a.setStatus(PaymentAttemptStatus.CANCELLED);
            a.setCompletedAt(Instant.now());
        }
        p.setStatus(PaymentStatus.CANCELLED);
        payments.saveAndFlush(p);
    }

    // ------------------------------------------------------------------ PY7

    /**
     * Stores the raw event, verifies its signature and applies it. A bad signature is stored (for audit) and then
     * refused; that is why this method keeps its transaction on {@code DomainException}.
     *
     * @param payload the parsed JSON body; supported types are {@code payment.captured} and {@code payment.failed},
     *                with {@code id}, {@code gatewayOrderRef}, {@code gatewayPaymentRef}, {@code amount},
     *                {@code code} and {@code message}. Other types are stored as IGNORED.
     */
    @Transactional(noRollbackFor = DomainException.class)
    public void receiveWebhook(String gatewayCode, String rawBody, String signature, Map<String, Object> payload) {
        Gateway gateway = gateways.findByCode(gatewayCode).filter(g -> g.getStatus() == ActiveStatus.ACTIVE)
                .orElseThrow(() -> new DomainException(ErrorCode.PAYMENT_GATEWAY_NOT_FOUND));
        String externalId = payload.get("id") == null ? "unknown-" + UUID.randomUUID() : payload.get("id").toString();
        if (gatewayEvents.existsByGatewayIdAndExternalEventId(gateway.getId(), externalId)) {
            log.info("Webhook event {} already received", externalId);
            return;
        }
        boolean valid = gatewayClient.verifyWebhook(rawBody, signature);
        GatewayEvent ev = new GatewayEvent();
        ev.setGateway(gateway);
        ev.setExternalEventId(externalId.length() > 100 ? externalId.substring(0, 100) : externalId);
        ev.setEventType(String.valueOf(payload.getOrDefault("type", "unknown")));
        ev.setPayload(payload);
        ev.setSignatureValid(valid);
        if (!valid) {
            ev.setProcessingStatus(GatewayEventProcessingStatus.FAILED);
            ev.setProcessedAt(Instant.now());
            gatewayEvents.saveAndFlush(ev);
            log.warn("Webhook from gateway {} rejected: bad signature", gatewayCode);
            throw new DomainException(ErrorCode.PAYMENT_WEBHOOK_SIGNATURE_INVALID);
        }
        ev.setProcessingStatus(apply(ev, payload));
        ev.setProcessedAt(Instant.now());
        gatewayEvents.saveAndFlush(ev);
    }

    private GatewayEventProcessingStatus apply(GatewayEvent ev, Map<String, Object> payload) {
        String type = ev.getEventType();
        if (!"payment.captured".equals(type) && !"payment.failed".equals(type)) {
            return GatewayEventProcessingStatus.IGNORED;
        }
        String orderRef = payload.get("gatewayOrderRef") == null ? null : payload.get("gatewayOrderRef").toString();
        PaymentAttempt a = orderRef == null ? null : attempts.findAll(Specs.<PaymentAttempt>eq("gatewayOrderRef", orderRef))
                .stream().findFirst().orElse(null);
        if (a == null) {
            return GatewayEventProcessingStatus.IGNORED;
        }
        ev.setPaymentAttempt(a);
        Payment p = payments.lockById(a.getPayment().getId()).orElseThrow();
        if (p.getStatus() != PaymentStatus.INITIATED) {
            return GatewayEventProcessingStatus.IGNORED;
        }
        if ("payment.failed".equals(type)) {
            fail(p, a, str(payload.get("code")), str(payload.get("message")));
            return GatewayEventProcessingStatus.PROCESSED;
        }
        Object amount = payload.get("amount");
        if (amount != null && new BigDecimal(amount.toString()).compareTo(p.getAmount()) != 0) {
            log.warn("Webhook amount {} differs from payment {} amount", amount, p.getId());
            return GatewayEventProcessingStatus.FAILED;
        }
        String paymentRef = str(payload.get("gatewayPaymentRef"));
        if (paymentRef == null) {
            return GatewayEventProcessingStatus.FAILED;
        }
        capture(p, a, paymentRef);
        return GatewayEventProcessingStatus.PROCESSED;
    }

    // ------------------------------------------------------------------ state changes

    private void capture(Payment p, PaymentAttempt a, String gatewayPaymentRef) {
        Instant now = Instant.now();
        a.setGatewayPaymentRef(gatewayPaymentRef);
        a.setStatus(PaymentAttemptStatus.CAPTURED);
        a.setCompletedAt(now);
        p.setStatus(PaymentStatus.CAPTURED);
        p.setCapturedAt(now);
        payments.saveAndFlush(p);
        log.info("Payment {} captured for order {}", p.getId(), p.getOrderId());
        events.publish(new PaymentCaptured(p.getId(), p.getOrderId(), p.getAmount(), false));
    }

    private void fail(Payment p, PaymentAttempt a, String code, String message) {
        a.setStatus(PaymentAttemptStatus.FAILED);
        a.setFailureCode(code);
        a.setFailureMessage(message);
        a.setCompletedAt(Instant.now());
        p.setStatus(PaymentStatus.FAILED);
        payments.saveAndFlush(p);
        log.info("Payment {} failed for order {}: {}", p.getId(), p.getOrderId(), code);
        events.publish(new PaymentFailed(p.getId(), p.getOrderId(), message == null ? "Payment failed" : message));
    }

    // ------------------------------------------------------------------ helpers

    private Gateway gatewayRow() {
        String code = properties.gatewayCode();
        return gateways.findByCode(code).filter(g -> g.getStatus() == ActiveStatus.ACTIVE).orElseGet(() -> {
            if (gateways.existsByCode(code)) {
                throw new DomainException(ErrorCode.PAYMENT_GATEWAY_NOT_FOUND);
            }
            Gateway g = new Gateway();
            g.setCode(code);
            g.setName("Simulated gateway");
            g.setStatus(ActiveStatus.ACTIVE);
            log.info("Creating gateway row {}", code);
            return gateways.saveAndFlush(g);
        });
    }

    private static PaymentAttempt latestAttempt(Payment p) {
        return p.getAttempts().stream().max(Comparator.comparingInt(PaymentAttempt::getAttemptNumber)).orElse(null);
    }

    private OrderView ownedOrder(UUID memberId, UUID orderId) {
        return orders.findOrder(orderId).filter(o -> o.memberId().equals(memberId))
                .orElseThrow(() -> DomainException.notFound("Order"));
    }

    private Payment visible(CallerPrincipal caller, UUID paymentId) {
        Payment p = payments.findById(paymentId).orElseThrow(() -> DomainException.notFound("Payment"));
        if (isSupport(caller) || (caller.isMember() && p.getMemberId().equals(caller.memberId()))) {
            return p;
        }
        throw DomainException.notFound("Payment");
    }

    static boolean isSupport(CallerPrincipal caller) {
        return caller.isSystem() || caller.hasRole("SUPPORT");
    }

    private static String str(Object o) {
        return o == null ? null : o.toString();
    }
}
