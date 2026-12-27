package com.bookworm.review.domain.model;

import com.bookworm.common.persistence.AppendOnlyEntity;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Immutable;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Maps {@code review.review_moderation}. */
@Entity
@Table(name = "review_moderation", schema = "review")
@Immutable
@Setter
@Getter
@NoArgsConstructor
public class ReviewModeration extends AppendOnlyEntity {

    /** FK review_id to review.review. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "review_id", nullable = false)
    private Review review;

    @Enumerated(EnumType.STRING)
    @Column(name = "decision", nullable = false, length = 20)
    private ModerationDecision decision;

    @Column(name = "reason", length = 500)
    private String reason;
}
