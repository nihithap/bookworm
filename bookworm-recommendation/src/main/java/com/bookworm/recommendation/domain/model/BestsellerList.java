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
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/** Maps {@code recommendation.bestseller_list}. */
@Entity
@Table(name = "bestseller_list", schema = "recommendation")
@SQLDelete(sql = "UPDATE recommendation.bestseller_list SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class BestsellerList extends AuditedEntity {

    @Enumerated(EnumType.STRING)
    @Column(name = "window_type", nullable = false, length = 10)
    private BestsellerListWindowType windowType;

    @Column(name = "window_start", nullable = false)
    private LocalDate windowStart;

    @Column(name = "window_end", nullable = false)
    private LocalDate windowEnd;

    /** Logical reference (catalog.category (NULL = overall)); no database FK. */
    @Column(name = "category_id")
    private UUID categoryId;

    @Column(name = "generated_at", nullable = false)
    private Instant generatedAt = Instant.now();

    /** Owned recommendation.bestseller_entry rows; cascade and orphan removal follow the aggregate boundary. */
    @OneToMany(mappedBy = "bestsellerList", cascade = CascadeType.ALL, orphanRemoval = true)
    @Setter(AccessLevel.NONE)
    private Set<BestsellerEntry> entries = new LinkedHashSet<>();

    public void addBestsellerEntry(BestsellerEntry child) {
        entries.add(child);
        child.setBestsellerList(this);
    }

    public void removeBestsellerEntry(BestsellerEntry child) {
        entries.remove(child);
        child.setBestsellerList(null);
    }
}
