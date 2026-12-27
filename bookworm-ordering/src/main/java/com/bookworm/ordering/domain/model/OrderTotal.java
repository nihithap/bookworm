package com.bookworm.ordering.domain.model;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.Subselect;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import java.math.BigDecimal;
import java.util.UUID;

/** Read-only projection of the view {@code ordering.v_order_total}. */
@Entity
@Immutable
@Subselect("select * from ordering.v_order_total")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OrderTotal {

    @Id
    @Column(name = "order_id")
    private UUID orderId;

    @Column(name = "order_number")
    private String orderNumber;

    @Column(name = "currency_id")
    private UUID currencyId;

    @Column(name = "subtotal_amount")
    private BigDecimal subtotalAmount;

    @Column(name = "tax_amount")
    private BigDecimal taxAmount;

    @Column(name = "shipping_amount")
    private BigDecimal shippingAmount;

    @Column(name = "discount_amount")
    private BigDecimal discountAmount;

    @Column(name = "grand_total_amount")
    private BigDecimal grandTotalAmount;
}
