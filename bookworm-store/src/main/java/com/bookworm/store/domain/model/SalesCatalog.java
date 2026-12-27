package com.bookworm.store.domain.model;

import com.bookworm.common.model.ActiveStatus;
import com.bookworm.common.persistence.AuditedEntity;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.util.UUID;

/** Maps {@code store.sales_catalog}. */
@Entity
@Table(name = "sales_catalog", schema = "store")
@SQLDelete(sql = "UPDATE store.sales_catalog SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class SalesCatalog extends AuditedEntity {

    @Column(name = "code", nullable = false, length = 40)
    private String code;

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "description", length = 500)
    private String description;

    /** Logical reference (identity.entitlement (NULL = public)); no database FK. */
    @Column(name = "required_entitlement_id")
    private UUID requiredEntitlementId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private ActiveStatus status = ActiveStatus.ACTIVE;
}
