package com.bookworm.promotion.domain.model;

import com.bookworm.common.persistence.AuditedEntity;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/** Maps {@code promotion.coupon}. */
@Entity
@Table(name = "coupon", schema = "promotion")
@SQLDelete(sql = "UPDATE promotion.coupon SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class Coupon extends AuditedEntity {

    @Column(name = "code", nullable = false, columnDefinition = "citext")
    private String code;

    @Column(name = "description", length = 300)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "discount_type", nullable = false, length = 15)
    private CouponDiscountType discountType;

    @Column(name = "discount_value", precision = 12, scale = 2)
    private BigDecimal discountValue;

    @Column(name = "max_discount_amount", precision = 12, scale = 2)
    private BigDecimal maxDiscountAmount;

    @Column(name = "min_order_amount", precision = 12, scale = 2)
    private BigDecimal minOrderAmount;

    /** FK to ref.currency (reference data owned by the catalog module; kept as an id here). */
    @Column(name = "currency_id")
    private UUID currencyId;

    @Column(name = "valid_from", nullable = false)
    private Instant validFrom;

    @Column(name = "valid_to", nullable = false)
    private Instant validTo;

    @Column(name = "global_usage_limit")
    private Integer globalUsageLimit;

    @Column(name = "per_member_usage_limit")
    private Integer perMemberUsageLimit;

    /** Logical reference (store.store (NULL = all stores)); no database FK. */
    @Column(name = "store_id")
    private UUID storeId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 15)
    private CouponStatus status = CouponStatus.DRAFT;

    /** Owned promotion.coupon_category rows; cascade and orphan removal follow the aggregate boundary. */
    @OneToMany(mappedBy = "coupon", cascade = CascadeType.ALL, orphanRemoval = true)
    @Setter(AccessLevel.NONE)
    private Set<CouponCategory> categories = new LinkedHashSet<>();

    public void addCouponCategory(CouponCategory child) {
        categories.add(child);
        child.setCoupon(this);
    }

    public void removeCouponCategory(CouponCategory child) {
        categories.remove(child);
        child.setCoupon(null);
    }
}
