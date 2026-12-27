package com.bookworm.promotion.domain.model;

import com.bookworm.common.persistence.AuditedEntity;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;

/** Maps {@code promotion.gift_points_account}. */
@Entity
@Table(name = "gift_points_account", schema = "promotion")
@SQLDelete(sql = "UPDATE promotion.gift_points_account SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class GiftPointsAccount extends AuditedEntity {

    /** Logical reference (identity.member); no database FK. */
    @Column(name = "member_id", nullable = false)
    private UUID memberId;

    @Column(name = "balance_points", nullable = false)
    private int balancePoints = 0;

    @Column(name = "held_points", nullable = false)
    private int heldPoints = 0;
}
