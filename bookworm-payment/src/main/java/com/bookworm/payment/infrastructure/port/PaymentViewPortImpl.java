package com.bookworm.payment.infrastructure.port;

import com.bookworm.api.model.OrderPaymentRef;
import com.bookworm.common.persistence.Specs;
import com.bookworm.contracts.port.FulfilmentPorts.PaymentViewPort;
import com.bookworm.payment.application.service.PaymentAssembler;
import com.bookworm.payment.domain.model.Payment;
import com.bookworm.payment.domain.model.PaymentStatus;
import com.bookworm.payment.domain.model.Refund;
import com.bookworm.payment.domain.repository.PaymentRepository;
import com.bookworm.payment.domain.repository.RefundRepository;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** What other modules may ask the payment module about an order. */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PaymentViewPortImpl implements PaymentViewPort {

    private static final Set<PaymentStatus> SETTLED = EnumSet.of(PaymentStatus.AUTHORISED, PaymentStatus.CAPTURED,
            PaymentStatus.PARTIALLY_REFUNDED, PaymentStatus.REFUNDED);

    private final PaymentRepository payments;
    private final RefundRepository refunds;
    private final PaymentAssembler assembler;

    @Override
    public List<OrderPaymentRef> paymentsOfOrder(UUID orderId) {
        return payments.findByOrderId(orderId).stream().sorted(Comparator.comparing(Payment::getCreatedAt))
                .map(p -> new OrderPaymentRef(p.getId(),
                        com.bookworm.api.model.PaymentMethod.valueOf(p.getPaymentMethod().name()),
                        com.bookworm.api.model.PaymentStatus.valueOf(p.getStatus().name()),
                        assembler.money(p.getAmount(), p.getCurrencyId())))
                .toList();
    }

    /** The newest refund of each return decides its status. */
    @Override
    public Map<UUID, String> refundStatusOfReturns(Collection<UUID> returnIds) {
        Map<UUID, String> result = new HashMap<>();
        if (returnIds == null || returnIds.isEmpty()) {
            return result;
        }
        refunds.findAll(Specs.<Refund>in("returnRequestId", returnIds)).stream()
                .sorted(Comparator.comparing(Refund::getCreatedAt))
                .forEach(r -> result.put(r.getReturnRequestId(), r.getStatus().name()));
        return result;
    }

    @Override
    public BigDecimal settledAmount(UUID orderId) {
        return payments.findByOrderId(orderId).stream().filter(p -> SETTLED.contains(p.getStatus()))
                .map(Payment::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    @Override
    public boolean hasSettledPayment(UUID orderId) {
        return settledAmount(orderId).signum() > 0;
    }
}
