package com.bookworm.catalog.domain.model;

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

/** Maps {@code catalog.book_category}. */
@Entity
@Table(name = "book_category", schema = "catalog")
@SQLDelete(sql = "UPDATE catalog.book_category SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class BookCategory extends AuditedEntity {

    /** FK book_id to catalog.book. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "book_id", nullable = false)
    private Book book;

    /** FK category_id to catalog.category. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false)
    private Category category;

    @Column(name = "is_primary", nullable = false)
    private boolean primary = false;
}
