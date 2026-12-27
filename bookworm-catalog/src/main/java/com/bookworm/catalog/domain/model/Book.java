package com.bookworm.catalog.domain.model;

import com.bookworm.common.persistence.AuditedEntity;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Set;

/** Maps {@code catalog.book}. */
@Entity
@Table(name = "book", schema = "catalog")
@SQLDelete(sql = "UPDATE catalog.book SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class Book extends AuditedEntity {

    @Column(name = "title", nullable = false, length = 300)
    private String title;

    @Column(name = "subtitle", length = 300)
    private String subtitle;

    @Column(name = "slug", nullable = false, length = 320)
    private String slug;

    @Column(name = "description", columnDefinition = "text")
    private String description;

    /** FK publisher_id to catalog.publisher. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "publisher_id", nullable = false)
    private Publisher publisher;

    @Column(name = "cover_image_url", length = 500)
    private String coverImageUrl;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private BookStatus status = BookStatus.DRAFT;

    @Column(name = "published_at")
    private Instant publishedAt;

    /** Owned catalog.book_author rows; cascade and orphan removal follow the aggregate boundary. */
    @OneToMany(mappedBy = "book", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("authorOrder ASC")
    @Setter(AccessLevel.NONE)
    private Set<BookAuthor> bookAuthors = new LinkedHashSet<>();

    /** Owned catalog.book_category rows; cascade and orphan removal follow the aggregate boundary. */
    @OneToMany(mappedBy = "book", cascade = CascadeType.ALL, orphanRemoval = true)
    @Setter(AccessLevel.NONE)
    private Set<BookCategory> bookCategories = new LinkedHashSet<>();

    /** Owned catalog.edition rows; cascade and orphan removal follow the aggregate boundary. */
    @OneToMany(mappedBy = "book", cascade = CascadeType.ALL, orphanRemoval = true)
    @Setter(AccessLevel.NONE)
    private Set<Edition> editions = new LinkedHashSet<>();

    public void addBookAuthor(BookAuthor child) {
        bookAuthors.add(child);
        child.setBook(this);
    }

    public void removeBookAuthor(BookAuthor child) {
        bookAuthors.remove(child);
        child.setBook(null);
    }

    public void addBookCategory(BookCategory child) {
        bookCategories.add(child);
        child.setBook(this);
    }

    public void removeBookCategory(BookCategory child) {
        bookCategories.remove(child);
        child.setBook(null);
    }

    public void addEdition(Edition child) {
        editions.add(child);
        child.setBook(this);
    }

    public void removeEdition(Edition child) {
        editions.remove(child);
        child.setBook(null);
    }
}
