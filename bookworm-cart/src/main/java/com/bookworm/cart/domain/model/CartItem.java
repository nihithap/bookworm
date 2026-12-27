package com.bookworm.cart.domain.model;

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
import java.util.UUID;

/** Maps {@code cart.cart_item}. */
@Entity
@Table(name = "cart_item", schema = "cart")
@SQLDelete(sql = "UPDATE cart.cart_item SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class CartItem extends AuditedEntity {

    /** FK cart_id to cart.cart. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "cart_id", nullable = false)
    private Cart cart;

    /** Logical reference (catalog.edition); no database FK. */
    @Column(name = "edition_id", nullable = false)
    private UUID editionId;

    @Column(name = "quantity", nullable = false)
    private int quantity;

    /** price snapshot at add time */
    @Column(name = "unit_price_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal unitPriceAmount;
}
