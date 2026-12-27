package com.bookworm.store.domain.model;

import com.bookworm.common.persistence.AuditedEntity;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Maps {@code store.store_sales_catalog}. */
@Entity
@Table(name = "store_sales_catalog", schema = "store")
@SQLDelete(sql = "UPDATE store.store_sales_catalog SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class StoreSalesCatalog extends AuditedEntity {

    /** FK store_id to store.store. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "store_id", nullable = false)
    private Store store;

    /** FK sales_catalog_id to store.sales_catalog. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sales_catalog_id", nullable = false)
    private SalesCatalog salesCatalog;
}
