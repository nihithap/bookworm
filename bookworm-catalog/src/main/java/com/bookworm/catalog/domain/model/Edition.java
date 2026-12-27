package com.bookworm.catalog.domain.model;

import com.bookworm.common.persistence.AuditedEntity;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.type.SqlTypes;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.Set;

/** Maps {@code catalog.edition}. */
@Entity
@Table(name = "edition", schema = "catalog")
@SQLDelete(sql = "UPDATE catalog.edition SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class Edition extends AuditedEntity {

    /** FK book_id to catalog.book. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "book_id", nullable = false)
    private Book book;

    /** FK format_id to ref.book_format. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "format_id", nullable = false)
    private BookFormat format;

    /** FK language_id to ref.language. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "language_id", nullable = false)
    private Language language;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "isbn13", nullable = false, length = 13, columnDefinition = "char(13)")
    private String isbn13;

    @Column(name = "page_count")
    private Integer pageCount;

    @Column(name = "weight_grams")
    private Integer weightGrams;

    @Column(name = "publication_date")
    private LocalDate publicationDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "availability_status", nullable = false, length = 20)
    private AvailabilityStatus availabilityStatus = AvailabilityStatus.IN_STOCK;

    /** Owned catalog.edition_price rows; cascade and orphan removal follow the aggregate boundary. */
    @OneToMany(mappedBy = "edition", cascade = CascadeType.ALL, orphanRemoval = true)
    @Setter(AccessLevel.NONE)
    private Set<EditionPrice> prices = new LinkedHashSet<>();

    public void addEditionPrice(EditionPrice child) {
        prices.add(child);
        child.setEdition(this);
    }

    public void removeEditionPrice(EditionPrice child) {
        prices.remove(child);
        child.setEdition(null);
    }
}
