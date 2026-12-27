package com.bookworm.engagement.domain.model;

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

/** Maps {@code engagement.author_follow}. */
@Entity
@Table(name = "author_follow", schema = "engagement")
@SQLDelete(sql = "UPDATE engagement.author_follow SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class AuthorFollow extends AuditedEntity {

    /** Logical reference (identity.member); no database FK. */
    @Column(name = "member_id", nullable = false)
    private UUID memberId;

    /** Logical reference (catalog.author); no database FK. */
    @Column(name = "author_id", nullable = false)
    private UUID authorId;
}
