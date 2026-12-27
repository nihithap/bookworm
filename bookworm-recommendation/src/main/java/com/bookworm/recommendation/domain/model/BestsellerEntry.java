package com.bookworm.recommendation.domain.model;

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

/** Maps {@code recommendation.bestseller_entry}. */
@Entity
@Table(name = "bestseller_entry", schema = "recommendation")
@SQLDelete(sql = "UPDATE recommendation.bestseller_entry SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class BestsellerEntry extends AuditedEntity {

    /** FK bestseller_list_id to recommendation.bestseller_list. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "bestseller_list_id", nullable = false)
    private BestsellerList bestsellerList;

    /** Logical reference (catalog.book); no database FK. */
    @Column(name = "book_id", nullable = false)
    private UUID bookId;

    @Column(name = "rank", nullable = false)
    private int rankValue;

    @Column(name = "sales_count", nullable = false)
    private int salesCount;
}
