package com.bookworm.identity.domain.model;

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
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.util.LinkedHashSet;
import java.util.Set;

/** Maps {@code identity.role}. */
@Entity
@Table(name = "role", schema = "identity")
@SQLDelete(sql = "UPDATE identity.role SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class Role extends AuditedEntity {

    @Column(name = "code", nullable = false, length = 40)
    private String code;

    @Column(name = "name", nullable = false, length = 80)
    private String name;

    @Column(name = "description", length = 255)
    private String description;

    /** Owned identity.role_entitlement rows; cascade and orphan removal follow the aggregate boundary. */
    @OneToMany(mappedBy = "role", cascade = CascadeType.ALL, orphanRemoval = true)
    @Setter(AccessLevel.NONE)
    private Set<RoleEntitlement> entitlements = new LinkedHashSet<>();

    public void addRoleEntitlement(RoleEntitlement child) {
        entitlements.add(child);
        child.setRole(this);
    }

    public void removeRoleEntitlement(RoleEntitlement child) {
        entitlements.remove(child);
        child.setRole(null);
    }
}
