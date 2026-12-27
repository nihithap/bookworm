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

/** Maps {@code identity.member_credential}. */
@Entity
@Table(name = "member_credential", schema = "identity")
@SQLDelete(sql = "UPDATE identity.member_credential SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class MemberCredential extends AuditedEntity {

    /** FK member_id to identity.member. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "member_id", nullable = false)
    private Member member;

    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    @Column(name = "hash_algorithm", nullable = false, length = 20)
    private String hashAlgorithm;

    @Column(name = "password_changed_at", nullable = false)
    private Instant passwordChangedAt = Instant.now();

    @Column(name = "failed_attempts", nullable = false)
    private short failedAttempts = (short) 0;

    @Column(name = "locked_until")
    private Instant lockedUntil;
}
