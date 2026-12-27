package com.bookworm.fulfilment.domain.model;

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
import java.time.Instant;
import java.util.UUID;

/** Maps {@code fulfilment.digital_entitlement}. */
@Entity
@Table(name = "digital_entitlement", schema = "fulfilment")
@SQLDelete(sql = "UPDATE fulfilment.digital_entitlement SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class DigitalEntitlement extends AuditedEntity {

    /** Logical reference (ordering.order_line); no database FK. */
    @Column(name = "order_line_id", nullable = false)
    private UUID orderLineId;

    /** Logical reference (identity.member); no database FK. */
    @Column(name = "member_id", nullable = false)
    private UUID memberId;

    /** Logical reference (catalog.edition); no database FK. */
    @Column(name = "edition_id", nullable = false)
    private UUID editionId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 10)
    private EntitlementStatus status = EntitlementStatus.ACTIVE;

    @Column(name = "granted_at", nullable = false)
    private Instant grantedAt = Instant.now();

    @Column(name = "expires_at")
    private Instant expiresAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "max_downloads")
    private Integer maxDownloads;
}
