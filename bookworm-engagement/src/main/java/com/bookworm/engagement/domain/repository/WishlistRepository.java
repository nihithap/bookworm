package com.bookworm.engagement.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.engagement.domain.model.Wishlist;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;

import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code engagement.wishlist}. */
public interface WishlistRepository extends BaseRepository<Wishlist> {

    /** Unique lookup, index {@code uq_wishlist_member}. */
    Optional<Wishlist> findByMemberId(UUID memberId);

    /** Unique lookup, index {@code uq_wishlist_member}. */
    boolean existsByMemberId(UUID memberId);

    /** Loads the aggregate with its owned collections in one query. */
    @EntityGraph(attributePaths = {"items"})
    Optional<Wishlist> findWithDetailsById(UUID id);
}
