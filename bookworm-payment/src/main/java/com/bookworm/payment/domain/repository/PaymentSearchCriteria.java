package com.bookworm.payment.domain.repository;

import com.bookworm.payment.domain.model.PaymentMethod;
import com.bookworm.payment.domain.model.PaymentStatus;
import lombok.Builder;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/**
 * Filters for listing payments (member payment history, finance and reconciliation). Every field is optional.
 *
 * @param orderId      payments of this order
 * @param memberId     payments made by this member
 * @param statuses     payment is in any of these statuses
 * @param methods      payment was made with any of these methods
 * @param minAmount    amount is at least this much (inclusive)
 * @param maxAmount    amount is at most this much (inclusive)
 * @param capturedFrom captured at or after this instant
 * @param capturedTo   captured before this instant (exclusive)
 */
@Builder(toBuilder = true)
public record PaymentSearchCriteria(
        UUID orderId,
        UUID memberId,
        Set<PaymentStatus> statuses,
        Set<PaymentMethod> methods,
        BigDecimal minAmount,
        BigDecimal maxAmount,
        Instant capturedFrom,
        Instant capturedTo) {

    public PaymentSearchCriteria {
        if (minAmount != null && maxAmount != null && minAmount.compareTo(maxAmount) > 0) {
            throw new IllegalArgumentException("minAmount must not exceed maxAmount");
        }
        if (capturedFrom != null && capturedTo != null && capturedFrom.isAfter(capturedTo)) {
            throw new IllegalArgumentException("capturedFrom must not be after capturedTo");
        }
    }
}
