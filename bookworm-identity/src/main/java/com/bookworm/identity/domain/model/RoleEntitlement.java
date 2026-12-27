package com.bookworm.identity.domain.model;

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

/** Maps {@code identity.role_entitlement}. */
@Entity
@Table(name = "role_entitlement", schema = "identity")
@SQLDelete(sql = "UPDATE identity.role_entitlement SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class RoleEntitlement extends AuditedEntity {

    /** FK role_id to identity.role. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "role_id", nullable = false)
    private Role role;

    /** FK entitlement_id to identity.entitlement. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "entitlement_id", nullable = false)
    private Entitlement entitlement;
}
