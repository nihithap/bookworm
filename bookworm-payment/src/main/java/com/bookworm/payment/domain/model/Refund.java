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
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Maps {@code payment.refund}. */
@Entity
@Table(name = "refund", schema = "payment")
@SQLDelete(sql = "UPDATE payment.refund SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class Refund extends AuditedEntity {

    /** FK payment_id to payment.payment. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "payment_id", nullable = false)
    private Payment payment;

    @Column(name = "refund_number", nullable = false, length = 30)
    private String refundNumber;

    /** Logical reference (ordering.return_request); no database FK. */
    @Column(name = "return_request_id")
    private UUID returnRequestId;

    /** SUM(refunds) <= captured amount (service rule) */
    @Column(name = "amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(name = "reason", nullable = false, length = 20)
    private RefundReason reason;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 12)
    private RefundStatus status = RefundStatus.REQUESTED;

    @Column(name = "gateway_refund_ref", length = 100)
    private String gatewayRefundRef;

    @Column(name = "idempotency_key", nullable = false, length = 64)
    private String idempotencyKey;

    @Column(name = "completed_at")
    private Instant completedAt;
}
