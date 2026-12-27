package com.bookworm.promotion.domain.model;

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
import java.util.UUID;

/** Maps {@code promotion.coupon_category}. */
@Entity
@Table(name = "coupon_category", schema = "promotion")
@SQLDelete(sql = "UPDATE promotion.coupon_category SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class CouponCategory extends AuditedEntity {

    /** FK coupon_id to promotion.coupon. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "coupon_id", nullable = false)
    private Coupon coupon;

    /** Logical reference (catalog.category); no database FK. */
    @Column(name = "category_id", nullable = false)
    private UUID categoryId;
}
