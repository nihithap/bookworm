package com.bookworm.review.domain.model;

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

/** Maps {@code review.review}. */
@Entity
@Table(name = "review", schema = "review")
@SQLDelete(sql = "UPDATE review.review SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class Review extends AuditedEntity {

    /** Logical reference (catalog.book); no database FK. */
    @Column(name = "book_id", nullable = false)
    private UUID bookId;

    /** Logical reference (identity.member); no database FK. */
    @Column(name = "member_id", nullable = false)
    private UUID memberId;

    /** Logical reference (ordering.customer_order; NOT NULL = verified purchase); no database FK. */
    @Column(name = "order_id")
    private UUID orderId;

    @Column(name = "rating", nullable = false)
    private short rating;

    @Column(name = "title", length = 200)
    private String title;

    @Column(name = "body", columnDefinition = "text")
    private String body;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 25)
    private ReviewStatus status = ReviewStatus.PENDING_MODERATION;
}
