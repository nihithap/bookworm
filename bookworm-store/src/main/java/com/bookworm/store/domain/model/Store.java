package com.bookworm.store.domain.model;

import com.bookworm.common.model.ActiveStatus;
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
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/** Maps {@code store.store}. */
@Entity
@Table(name = "store", schema = "store")
@SQLDelete(sql = "UPDATE store.store SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class Store extends AuditedEntity {

    @Column(name = "code", nullable = false, length = 30)
    private String code;

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    /** FK to ref.currency (reference data owned by the catalog module; kept as an id here). */
    @Column(name = "default_currency_id", nullable = false)
    private UUID defaultCurrencyId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private ActiveStatus status = ActiveStatus.ACTIVE;

    /** Owned store.store_policy rows; cascade and orphan removal follow the aggregate boundary. */
    @OneToMany(mappedBy = "store", cascade = CascadeType.ALL, orphanRemoval = true)
    @Setter(AccessLevel.NONE)
    private Set<StorePolicy> policies = new LinkedHashSet<>();

    /** Owned store.store_sales_catalog rows; cascade and orphan removal follow the aggregate boundary. */
    @OneToMany(mappedBy = "store", cascade = CascadeType.ALL, orphanRemoval = true)
    @Setter(AccessLevel.NONE)
    private Set<StoreSalesCatalog> salesCatalogs = new LinkedHashSet<>();

    public void addStorePolicy(StorePolicy child) {
        policies.add(child);
        child.setStore(this);
    }

    public void removeStorePolicy(StorePolicy child) {
        policies.remove(child);
        child.setStore(null);
    }

    public void addStoreSalesCatalog(StoreSalesCatalog child) {
        salesCatalogs.add(child);
        child.setStore(this);
    }

    public void removeStoreSalesCatalog(StoreSalesCatalog child) {
        salesCatalogs.remove(child);
        child.setStore(null);
    }
}
