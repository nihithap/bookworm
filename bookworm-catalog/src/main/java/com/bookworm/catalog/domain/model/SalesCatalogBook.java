package com.bookworm.catalog.domain.model;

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

/** Maps {@code catalog.sales_catalog_book}. */
@Entity
@Table(name = "sales_catalog_book", schema = "catalog")
@SQLDelete(sql = "UPDATE catalog.sales_catalog_book SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class SalesCatalogBook extends AuditedEntity {

    /** Logical reference (store.sales_catalog); no database FK. */
    @Column(name = "sales_catalog_id", nullable = false)
    private UUID salesCatalogId;

    /** FK book_id to catalog.book. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "book_id", nullable = false)
    private Book book;
}
