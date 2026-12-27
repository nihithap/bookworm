package com.bookworm.ordering.domain.model;

import com.bookworm.common.persistence.AuditedEntity;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.type.SqlTypes;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;

/** Maps {@code ordering.order_line}. */
@Entity
@Table(name = "order_line", schema = "ordering")
@SQLDelete(sql = "UPDATE ordering.order_line SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class OrderLine extends AuditedEntity {

    /** FK order_id to ordering.customer_order. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false)
    private CustomerOrder customerOrder;

    @Column(name = "line_number", nullable = false)
    private short lineNumber;

    /** Logical reference (catalog.edition); no database FK. */
    @Column(name = "edition_id", nullable = false)
    private UUID editionId;

    /** Logical reference (catalog.book); no database FK. */
    @Column(name = "book_id", nullable = false)
    private UUID bookId;

    @Column(name = "title_snapshot", nullable = false, length = 300)
    private String titleSnapshot;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "isbn13_snapshot", nullable = false, length = 13, columnDefinition = "char(13)")
    private String isbn13Snapshot;

    @Enumerated(EnumType.STRING)
    @Column(name = "fulfilment_type", nullable = false, length = 10)
    private FulfilmentType fulfilmentType;

    @Column(name = "quantity", nullable = false)
    private int quantity;

    @Column(name = "unit_price_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal unitPriceAmount;

    @Column(name = "tax_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal taxAmount = BigDecimal.ZERO;
}
