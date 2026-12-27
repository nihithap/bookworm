package com.bookworm.store.domain.model;

import com.bookworm.common.persistence.AuditedEntity;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;

/** Maps {@code store.store_policy}. */
@Entity
@Table(name = "store_policy", schema = "store")
@SQLDelete(sql = "UPDATE store.store_policy SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class StorePolicy extends AuditedEntity {

    /** FK store_id to store.store. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "store_id", nullable = false)
    private Store store;

    @Column(name = "effective_from", nullable = false)
    private LocalDate effectiveFrom;

    @Column(name = "effective_to")
    private LocalDate effectiveTo;

    @Column(name = "return_allowed", nullable = false)
    private boolean returnAllowed = true;

    @Column(name = "return_window_days")
    private Short returnWindowDays;

    @Column(name = "free_shipping_threshold_amount", precision = 12, scale = 2)
    private BigDecimal freeShippingThresholdAmount;

    @Column(name = "cod_allowed", nullable = false)
    private boolean codAllowed = false;

    @Column(name = "tax_inclusive_pricing", nullable = false)
    private boolean taxInclusivePricing = true;

    @Column(name = "max_item_quantity_per_line", nullable = false)
    private short maxItemQuantityPerLine = (short) 10;

    @Column(name = "gift_point_value_amount", nullable = false, precision = 12, scale = 4)
    private BigDecimal giftPointValueAmount = BigDecimal.ZERO;

    @Column(name = "points_earn_rate", nullable = false, precision = 8, scale = 4)
    private BigDecimal pointsEarnRate = BigDecimal.ZERO;
}
