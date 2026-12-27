package com.bookworm.cart.domain.model;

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
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/** Maps {@code cart.cart}. */
@Entity
@Table(name = "cart", schema = "cart")
@SQLDelete(sql = "UPDATE cart.cart SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class Cart extends AuditedEntity {

    /** Logical reference (identity.member); no database FK. */
    @Column(name = "member_id")
    private UUID memberId;

    /** Logical reference (identity.guest_session); no database FK. */
    @Column(name = "guest_session_id")
    private UUID guestSessionId;

    /** Logical reference (store.store); no database FK. */
    @Column(name = "store_id", nullable = false)
    private UUID storeId;

    /** FK to ref.currency (reference data owned by the catalog module; kept as an id here). */
    @Column(name = "currency_id", nullable = false)
    private UUID currencyId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private CartStatus status = CartStatus.ACTIVE;

    /** FK merged_into_cart_id to cart.cart. */
    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "merged_into_cart_id")
    private Cart mergedIntoCart;

    @Column(name = "last_activity_at", nullable = false)
    private Instant lastActivityAt = Instant.now();

    /** Owned cart.cart_item rows; cascade and orphan removal follow the aggregate boundary. */
    @OneToMany(mappedBy = "cart", cascade = CascadeType.ALL, orphanRemoval = true)
    @Setter(AccessLevel.NONE)
    private Set<CartItem> items = new LinkedHashSet<>();

    public void addCartItem(CartItem child) {
        items.add(child);
        child.setCart(this);
    }

    public void removeCartItem(CartItem child) {
        items.remove(child);
        child.setCart(null);
    }
}
