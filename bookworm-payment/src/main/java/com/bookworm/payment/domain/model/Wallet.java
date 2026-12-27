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
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;

/** Maps {@code payment.wallet}. */
@Entity
@Table(name = "wallet", schema = "payment")
@SQLDelete(sql = "UPDATE payment.wallet SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class Wallet extends AuditedEntity {

    /** Logical reference (identity.member); no database FK. */
    @Column(name = "member_id", nullable = false)
    private UUID memberId;

    /** FK to ref.currency (reference data owned by the catalog module; kept as an id here). */
    @Column(name = "currency_id", nullable = false)
    private UUID currencyId;

    @Column(name = "balance_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal balanceAmount = BigDecimal.ZERO;

    @Column(name = "held_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal heldAmount = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 10)
    private WalletStatus status = WalletStatus.ACTIVE;
}
