package com.bookworm.ordering.domain.model;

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

/** Maps {@code ordering.checkout_session}. */
@Entity
@Table(name = "checkout_session", schema = "ordering")
@SQLDelete(sql = "UPDATE ordering.checkout_session SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class CheckoutSession extends AuditedEntity {

    /** Logical reference (cart.cart); no database FK. */
    @Column(name = "cart_id", nullable = false)
    private UUID cartId;

    /** Logical reference (identity.member); no database FK. */
    @Column(name = "member_id", nullable = false)
    private UUID memberId;

    /** Logical reference (store.store); no database FK. */
    @Column(name = "store_id", nullable = false)
    private UUID storeId;

    /** FK to ref.currency (reference data owned by the catalog module; kept as an id here). */
    @Column(name = "currency_id", nullable = false)
    private UUID currencyId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 25)
    private CheckoutStatus status = CheckoutStatus.STARTED;

    /** Logical reference (identity.address); no database FK. */
    @Column(name = "shipping_address_id")
    private UUID shippingAddressId;

    /** Logical reference (fulfilment.shipping_method); no database FK. */
    @Column(name = "shipping_method_id")
    private UUID shippingMethodId;

    @Column(name = "shipping_amount", precision = 12, scale = 2)
    private BigDecimal shippingAmount;

    /** Logical reference (promotion.coupon); no database FK. */
    @Column(name = "coupon_id")
    private UUID couponId;

    @Column(name = "gift_points_to_redeem", nullable = false)
    private int giftPointsToRedeem = 0;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    /** Owned ordering.checkout_line rows; cascade and orphan removal follow the aggregate boundary. */
    @OneToMany(mappedBy = "checkoutSession", cascade = CascadeType.ALL, orphanRemoval = true)
    @Setter(AccessLevel.NONE)
    private Set<CheckoutLine> lines = new LinkedHashSet<>();

    public void addCheckoutLine(CheckoutLine child) {
        lines.add(child);
        child.setCheckoutSession(this);
    }

    public void removeCheckoutLine(CheckoutLine child) {
        lines.remove(child);
        child.setCheckoutSession(null);
    }
}
