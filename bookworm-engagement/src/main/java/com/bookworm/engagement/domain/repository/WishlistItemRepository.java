package com.bookworm.engagement.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.engagement.domain.model.WishlistItem;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code engagement.wishlist_item}. */
public interface WishlistItemRepository extends BaseRepository<WishlistItem> {

    /** Unique lookup, index {@code uq_wishlist_item}. */
    Optional<WishlistItem> findByWishlistIdAndBookId(UUID wishlistId, UUID bookId);

    /** Unique lookup, index {@code uq_wishlist_item}. */
    boolean existsByWishlistIdAndBookId(UUID wishlistId, UUID bookId);

    /** Index {@code ix_wishlist_item_book_id}. */
    Page<WishlistItem> findByBookId(UUID bookId, Pageable pageable);

    /** Index {@code ix_wishlist_item_book_id}. */
    List<WishlistItem> findByBookId(UUID bookId);

    /** Index {@code ix_wishlist_item_currency_id}. */
    Page<WishlistItem> findByCurrencyId(UUID currencyId, Pageable pageable);

    /** Index {@code ix_wishlist_item_currency_id}. */
    List<WishlistItem> findByCurrencyId(UUID currencyId);
}
