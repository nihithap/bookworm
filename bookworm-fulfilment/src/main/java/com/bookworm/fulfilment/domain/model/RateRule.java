package com.bookworm.fulfilment.domain.model;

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

/** Maps {@code fulfilment.rate_rule}. */
@Entity
@Table(name = "rate_rule", schema = "fulfilment")
@SQLDelete(sql = "UPDATE fulfilment.rate_rule SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class RateRule extends AuditedEntity {

    /** FK rate_card_id to fulfilment.rate_card. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "rate_card_id", nullable = false)
    private RateCard rateCard;

    /** FK shipping_zone_id to fulfilment.shipping_zone. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "shipping_zone_id", nullable = false)
    private ShippingZone shippingZone;

    /** FK shipping_method_id to fulfilment.shipping_method. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "shipping_method_id", nullable = false)
    private ShippingMethod shippingMethod;

    @Column(name = "min_weight_grams", nullable = false)
    private int minWeightGrams;

    @Column(name = "max_weight_grams", nullable = false)
    private int maxWeightGrams;

    @Column(name = "price_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal priceAmount;

    @Column(name = "sla_min_days", nullable = false)
    private short slaMinDays;

    @Column(name = "sla_max_days", nullable = false)
    private short slaMaxDays;
}
