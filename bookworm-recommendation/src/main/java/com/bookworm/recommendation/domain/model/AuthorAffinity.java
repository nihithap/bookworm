package com.bookworm.recommendation.domain.model;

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
import java.math.BigDecimal;
import java.util.UUID;

/** Maps {@code recommendation.author_affinity}. */
@Entity
@Table(name = "author_affinity", schema = "recommendation")
@SQLDelete(sql = "UPDATE recommendation.author_affinity SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class AuthorAffinity extends AuditedEntity {

    /** FK taste_profile_id to recommendation.taste_profile. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "taste_profile_id", nullable = false)
    private TasteProfile tasteProfile;

    /** Logical reference (catalog.author); no database FK. */
    @Column(name = "author_id", nullable = false)
    private UUID authorId;

    @Column(name = "score", nullable = false, precision = 8, scale = 4)
    private BigDecimal score;
}
