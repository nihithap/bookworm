package com.bookworm.cart.domain.repository;

import com.bookworm.cart.domain.model.CartItem;
import com.bookworm.common.persistence.BaseRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code cart.cart_item}. */
public interface CartItemRepository extends BaseRepository<CartItem> {

    /** Unique lookup, index {@code uq_cart_item}. */
    Optional<CartItem> findByCartIdAndEditionId(UUID cartId, UUID editionId);

    /** Unique lookup, index {@code uq_cart_item}. */
    boolean existsByCartIdAndEditionId(UUID cartId, UUID editionId);

    /** Index {@code ix_cart_item_edition_id}. */
    Page<CartItem> findByEditionId(UUID editionId, Pageable pageable);

    /** Index {@code ix_cart_item_edition_id}. */
    List<CartItem> findByEditionId(UUID editionId);
}
