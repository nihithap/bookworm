package com.bookworm.recommendation.domain.model;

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

/** Maps {@code recommendation.related_book}. */
@Entity
@Table(name = "related_book", schema = "recommendation")
@SQLDelete(sql = "UPDATE recommendation.related_book SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class RelatedBook extends AuditedEntity {

    /** Logical reference (catalog.book); no database FK. */
    @Column(name = "book_id", nullable = false)
    private UUID bookId;

    /** Logical reference (catalog.book); no database FK. */
    @Column(name = "related_book_id", nullable = false)
    private UUID relatedBookId;

    @Enumerated(EnumType.STRING)
    @Column(name = "relation_type", nullable = false, length = 15)
    private RelatedBookRelationType relationType;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder = 0;
}
