package com.bookworm.payment.domain.model;

import com.bookworm.common.persistence.AuditedEntity;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;

/** Maps {@code payment.payment_attempt}. */
@Entity
@Table(name = "payment_attempt", schema = "payment")
@SQLDelete(sql = "UPDATE payment.payment_attempt SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class PaymentAttempt extends AuditedEntity {

    /** FK payment_id to payment.payment. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "payment_id", nullable = false)
    private Payment payment;

    /** FK gateway_id to payment.gateway; NULL for WALLET / COD */
    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "gateway_id")
    private Gateway gateway;

    @Column(name = "attempt_number", nullable = false)
    private short attemptNumber;

    @Column(name = "gateway_order_ref", length = 100)
    private String gatewayOrderRef;

    @Column(name = "gateway_payment_ref", length = 100)
    private String gatewayPaymentRef;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 15)
    private PaymentAttemptStatus status = PaymentAttemptStatus.INITIATED;

    @Column(name = "failure_code", length = 50)
    private String failureCode;

    @Column(name = "failure_message", length = 300)
    private String failureMessage;

    @Column(name = "completed_at")
    private Instant completedAt;
}
