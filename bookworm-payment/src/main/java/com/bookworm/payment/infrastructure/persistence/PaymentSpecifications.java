package com.bookworm.payment.infrastructure.persistence;

import com.bookworm.common.persistence.Specs;
import com.bookworm.payment.domain.model.Payment;
import com.bookworm.payment.domain.repository.PaymentSearchCriteria;
import org.springframework.data.jpa.domain.Specification;

final class PaymentSpecifications {

    private PaymentSpecifications() {
    }

    static Specification<Payment> matching(PaymentSearchCriteria c) {
        return Specs.<Payment>eq("orderId", c.orderId())
                .and(Specs.eq("memberId", c.memberId()))
                .and(Specs.in("status", c.statuses()))
                .and(Specs.in("paymentMethod", c.methods()))
                .and(Specs.ge("amount", c.minAmount()))
                .and(Specs.le("amount", c.maxAmount()))
                .and(Specs.inRange("capturedAt", c.capturedFrom(), c.capturedTo()));
    }
}
