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
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/** Maps {@code identity.member}. */
@Entity
@Table(name = "member", schema = "identity")
@SQLDelete(sql = "UPDATE identity.member SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class Member extends AuditedEntity {

    @Column(name = "email", nullable = false, columnDefinition = "citext")
    private String email;

    @Column(name = "phone", length = 20)
    private String phone;

    @Column(name = "first_name", nullable = false, length = 80)
    private String firstName;

    @Column(name = "last_name", length = 80)
    private String lastName;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private MemberStatus status = MemberStatus.REGISTERED;

    @Column(name = "email_verified_at")
    private Instant emailVerifiedAt;

    @Column(name = "last_login_at")
    private Instant lastLoginAt;

    /** FK to ref.language (reference data owned by the catalog module; kept as an id here). */
    @Column(name = "preferred_language_id")
    private UUID preferredLanguageId;

    /** Owned identity.address rows; cascade and orphan removal follow the aggregate boundary. */
    @OneToMany(mappedBy = "member", cascade = CascadeType.ALL, orphanRemoval = true)
    @Setter(AccessLevel.NONE)
    private Set<Address> addresses = new LinkedHashSet<>();

    /** Owned identity.member_role rows; cascade and orphan removal follow the aggregate boundary. */
    @OneToMany(mappedBy = "member", cascade = CascadeType.ALL, orphanRemoval = true)
    @Setter(AccessLevel.NONE)
    private Set<MemberRole> roles = new LinkedHashSet<>();

    /** Owned identity.member_entitlement rows; cascade and orphan removal follow the aggregate boundary. */
    @OneToMany(mappedBy = "member", cascade = CascadeType.ALL, orphanRemoval = true)
    @Setter(AccessLevel.NONE)
    private Set<MemberEntitlement> entitlements = new LinkedHashSet<>();

    public void addAddress(Address child) {
        addresses.add(child);
        child.setMember(this);
    }

    public void removeAddress(Address child) {
        addresses.remove(child);
        child.setMember(null);
    }

    public void addMemberRole(MemberRole child) {
        roles.add(child);
        child.setMember(this);
    }

    public void removeMemberRole(MemberRole child) {
        roles.remove(child);
        child.setMember(null);
    }

    public void addMemberEntitlement(MemberEntitlement child) {
        entitlements.add(child);
        child.setMember(this);
    }

    public void removeMemberEntitlement(MemberEntitlement child) {
        entitlements.remove(child);
        child.setMember(null);
    }
}
