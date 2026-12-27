package com.bookworm.recommendation.domain.model;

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
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/** Maps {@code recommendation.taste_profile}. */
@Entity
@Table(name = "taste_profile", schema = "recommendation")
@SQLDelete(sql = "UPDATE recommendation.taste_profile SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class TasteProfile extends AuditedEntity {

    /** Logical reference (identity.member); no database FK. */
    @Column(name = "member_id", nullable = false)
    private UUID memberId;

    @Column(name = "last_rebuilt_at")
    private Instant lastRebuiltAt;

    /** Owned recommendation.category_affinity rows; cascade and orphan removal follow the aggregate boundary. */
    @OneToMany(mappedBy = "tasteProfile", cascade = CascadeType.ALL, orphanRemoval = true)
    @Setter(AccessLevel.NONE)
    private Set<CategoryAffinity> categoryAffinities = new LinkedHashSet<>();

    /** Owned recommendation.author_affinity rows; cascade and orphan removal follow the aggregate boundary. */
    @OneToMany(mappedBy = "tasteProfile", cascade = CascadeType.ALL, orphanRemoval = true)
    @Setter(AccessLevel.NONE)
    private Set<AuthorAffinity> authorAffinities = new LinkedHashSet<>();

    public void addCategoryAffinity(CategoryAffinity child) {
        categoryAffinities.add(child);
        child.setTasteProfile(this);
    }

    public void removeCategoryAffinity(CategoryAffinity child) {
        categoryAffinities.remove(child);
        child.setTasteProfile(null);
    }

    public void addAuthorAffinity(AuthorAffinity child) {
        authorAffinities.add(child);
        child.setTasteProfile(this);
    }

    public void removeAuthorAffinity(AuthorAffinity child) {
        authorAffinities.remove(child);
        child.setTasteProfile(null);
    }
}
