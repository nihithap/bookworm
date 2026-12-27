package com.bookworm.engagement.domain.model;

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
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/** Maps {@code engagement.wishlist}. */
@Entity
@Table(name = "wishlist", schema = "engagement")
@SQLDelete(sql = "UPDATE engagement.wishlist SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class Wishlist extends AuditedEntity {

    /** Logical reference (identity.member); no database FK. */
    @Column(name = "member_id", nullable = false)
    private UUID memberId;

    /** Owned engagement.wishlist_item rows; cascade and orphan removal follow the aggregate boundary. */
    @OneToMany(mappedBy = "wishlist", cascade = CascadeType.ALL, orphanRemoval = true)
    @Setter(AccessLevel.NONE)
    private Set<WishlistItem> items = new LinkedHashSet<>();

    public void addWishlistItem(WishlistItem child) {
        items.add(child);
        child.setWishlist(this);
    }

    public void removeWishlistItem(WishlistItem child) {
        items.remove(child);
        child.setWishlist(null);
    }
}
