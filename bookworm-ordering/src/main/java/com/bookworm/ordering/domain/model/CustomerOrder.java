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
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/** Maps {@code ordering.customer_order}. */
@Entity
@Table(name = "customer_order", schema = "ordering")
@SQLDelete(sql = "UPDATE ordering.customer_order SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class CustomerOrder extends AuditedEntity {

    @Column(name = "order_number", nullable = false, length = 30)
    private String orderNumber;

    /** Logical reference (identity.member); no database FK. */
    @Column(name = "member_id", nullable = false)
    private UUID memberId;

    /** Logical reference (store.store); no database FK. */
    @Column(name = "store_id", nullable = false)
    private UUID storeId;

    /** FK checkout_session_id to ordering.checkout_session. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "checkout_session_id", nullable = false)
    private CheckoutSession checkoutSession;

    /** FK to ref.currency (reference data owned by the catalog module; kept as an id here). */
    @Column(name = "currency_id", nullable = false)
    private UUID currencyId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private OrderStatus status = OrderStatus.CREATED;

    /** Logical reference (fulfilment.shipping_method); no database FK. */
    @Column(name = "shipping_method_id")
    private UUID shippingMethodId;

    @Column(name = "shipping_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal shippingAmount = BigDecimal.ZERO;

    @Column(name = "cancel_reason", length = 300)
    private String cancelReason;

    /** Owned ordering.order_line rows; cascade and orphan removal follow the aggregate boundary. */
    @OneToMany(mappedBy = "customerOrder", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("lineNumber ASC")
    @Setter(AccessLevel.NONE)
    private Set<OrderLine> lines = new LinkedHashSet<>();

    /** Owned ordering.order_address rows; cascade and orphan removal follow the aggregate boundary. */
    @OneToMany(mappedBy = "customerOrder", cascade = CascadeType.ALL, orphanRemoval = true)
    @Setter(AccessLevel.NONE)
    private Set<OrderAddress> addresses = new LinkedHashSet<>();

    /** Owned ordering.order_discount rows; cascade and orphan removal follow the aggregate boundary. */
    @OneToMany(mappedBy = "customerOrder", cascade = CascadeType.ALL, orphanRemoval = true)
    @Setter(AccessLevel.NONE)
    private Set<OrderDiscount> discounts = new LinkedHashSet<>();

    public void addOrderLine(OrderLine child) {
        lines.add(child);
        child.setCustomerOrder(this);
    }

    public void removeOrderLine(OrderLine child) {
        lines.remove(child);
        child.setCustomerOrder(null);
    }

    public void addOrderAddress(OrderAddress child) {
        addresses.add(child);
        child.setCustomerOrder(this);
    }

    public void removeOrderAddress(OrderAddress child) {
        addresses.remove(child);
        child.setCustomerOrder(null);
    }

    public void addOrderDiscount(OrderDiscount child) {
        discounts.add(child);
        child.setCustomerOrder(this);
    }

    public void removeOrderDiscount(OrderDiscount child) {
        discounts.remove(child);
        child.setCustomerOrder(null);
    }
}
