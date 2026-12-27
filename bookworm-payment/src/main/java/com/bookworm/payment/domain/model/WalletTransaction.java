package com.bookworm.payment.domain.model;

import com.bookworm.common.persistence.AppendOnlyEntity;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Immutable;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;

/** Maps {@code payment.wallet_transaction}. */
@Entity
@Table(name = "wallet_transaction", schema = "payment")
@Immutable
@Setter
@Getter
@NoArgsConstructor
public class WalletTransaction extends AppendOnlyEntity {

    /** FK wallet_id to payment.wallet. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "wallet_id", nullable = false)
    private Wallet wallet;

    @Enumerated(EnumType.STRING)
    @Column(name = "tx_type", nullable = false, length = 10)
    private WalletTransactionType txType;

    @Column(name = "amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(name = "reference_type", nullable = false, length = 15)
    private WalletTransactionReferenceType referenceType;

    @Column(name = "reference_id")
    private UUID referenceId;
}
