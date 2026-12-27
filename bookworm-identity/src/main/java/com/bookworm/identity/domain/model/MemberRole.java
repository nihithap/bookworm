package com.bookworm.identity.domain.model;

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
import java.time.Instant;
import java.util.UUID;

/** Maps {@code identity.member_role}. */
@Entity
@Table(name = "member_role", schema = "identity")
@SQLDelete(sql = "UPDATE identity.member_role SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class MemberRole extends AuditedEntity {

    /** FK member_id to identity.member. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "member_id", nullable = false)
    private Member member;

    /** FK role_id to identity.role. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "role_id", nullable = false)
    private Role role;

    /** Logical reference (store.store (NULL = platform-wide)); no database FK. */
    @Column(name = "store_id")
    private UUID storeId;

    @Column(name = "granted_at", nullable = false)
    private Instant grantedAt = Instant.now();
}
