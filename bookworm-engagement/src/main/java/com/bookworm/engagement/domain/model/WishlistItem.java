package com.bookworm.engagement.domain.model;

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

/** Maps {@code engagement.wishlist_item}. */
@Entity
@Table(name = "wishlist_item", schema = "engagement")
@SQLDelete(sql = "UPDATE engagement.wishlist_item SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class WishlistItem extends AuditedEntity {

    /** FK wishlist_id to engagement.wishlist. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "wishlist_id", nullable = false)
    private Wishlist wishlist;

    /** Logical reference (catalog.book); no database FK. */
    @Column(name = "book_id", nullable = false)
    private UUID bookId;

    @Column(name = "price_when_added_amount", precision = 12, scale = 2)
    private BigDecimal priceWhenAddedAmount;

    /** FK to ref.currency (reference data owned by the catalog module; kept as an id here). */
    @Column(name = "currency_id")
    private UUID currencyId;
}
