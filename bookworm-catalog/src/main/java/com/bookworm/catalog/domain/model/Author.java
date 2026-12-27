package com.bookworm.catalog.domain.model;

import com.bookworm.common.persistence.AuditedEntity;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** Maps {@code catalog.author}. */
@Entity
@Table(name = "author", schema = "catalog")
@SQLDelete(sql = "UPDATE catalog.author SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class Author extends AuditedEntity {

    @Column(name = "display_name", nullable = false, length = 200)
    private String displayName;

    @Column(name = "slug", nullable = false, length = 220)
    private String slug;

    @Column(name = "biography", columnDefinition = "text")
    private String biography;

    @Column(name = "photo_url", length = 500)
    private String photoUrl;
}
