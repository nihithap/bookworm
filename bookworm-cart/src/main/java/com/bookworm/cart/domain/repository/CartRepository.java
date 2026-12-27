package com.bookworm.cart.domain.repository;

import com.bookworm.cart.domain.model.Cart;
import com.bookworm.cart.domain.model.CartStatus;
import com.bookworm.common.persistence.BaseRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code cart.cart}. */
public interface CartRepository extends BaseRepository<Cart> {

    /** Loads the row with {@code SELECT ... FOR UPDATE}; waits for a competing lock holder (bound the wait with PostgreSQL {@code lock_timeout}). Call inside a transaction. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from Cart e where e.id = :id")
    Optional<Cart> lockById(@Param("id") UUID id);

    /** The member's most recently used cart in the given status. */
    Optional<Cart> findFirstByMemberIdAndStatusOrderByLastActivityAtDesc(UUID memberId, CartStatus status);

    /** The guest session's most recently used cart in the given status. */
    Optional<Cart> findFirstByGuestSessionIdAndStatusOrderByLastActivityAtDesc(UUID guestSessionId, CartStatus status);

    /** Carts idle since before {@code threshold}, for abandonment sweeps. */
    Page<Cart> findByStatusAndLastActivityAtBefore(CartStatus status, Instant threshold, Pageable pageable);

    /** Index {@code ix_cart_abandonment}. */
    Page<Cart> findByLastActivityAtBefore(Instant lastActivityAt, Pageable pageable);

    /** Index {@code ix_cart_abandonment}. */
    List<Cart> findByLastActivityAtBefore(Instant lastActivityAt);

    /** Index {@code ix_cart_currency_id}. */
    Page<Cart> findByCurrencyId(UUID currencyId, Pageable pageable);

    /** Index {@code ix_cart_currency_id}. */
    List<Cart> findByCurrencyId(UUID currencyId);

    /** Index {@code ix_cart_guest_session_id}. */
    Page<Cart> findByGuestSessionId(UUID guestSessionId, Pageable pageable);

    /** Index {@code ix_cart_guest_session_id}. */
    List<Cart> findByGuestSessionId(UUID guestSessionId);

    /** Index {@code ix_cart_member_id}. */
    Page<Cart> findByMemberId(UUID memberId, Pageable pageable);

    /** Index {@code ix_cart_member_id}. */
    List<Cart> findByMemberId(UUID memberId);

    /** Index {@code ix_cart_merged_into_cart_id}. */
    Page<Cart> findByMergedIntoCartId(UUID mergedIntoCartId, Pageable pageable);

    /** Index {@code ix_cart_merged_into_cart_id}. */
    List<Cart> findByMergedIntoCartId(UUID mergedIntoCartId);

    /** Index {@code ix_cart_store_id}. */
    Page<Cart> findByStoreId(UUID storeId, Pageable pageable);

    /** Index {@code ix_cart_store_id}. */
    List<Cart> findByStoreId(UUID storeId);

    /** Index {@code uq_cart_active_guest}. */
    Page<Cart> findByGuestSessionIdAndStoreId(UUID guestSessionId, UUID storeId, Pageable pageable);

    /** Index {@code uq_cart_active_guest}. */
    List<Cart> findByGuestSessionIdAndStoreId(UUID guestSessionId, UUID storeId);

    /** Index {@code uq_cart_active_member}. */
    Page<Cart> findByMemberIdAndStoreId(UUID memberId, UUID storeId, Pageable pageable);

    /** Index {@code uq_cart_active_member}. */
    List<Cart> findByMemberIdAndStoreId(UUID memberId, UUID storeId);

    /** Loads the aggregate with its owned collections in one query. */
    @EntityGraph(attributePaths = {"items"})
    Optional<Cart> findWithDetailsById(UUID id);
}
