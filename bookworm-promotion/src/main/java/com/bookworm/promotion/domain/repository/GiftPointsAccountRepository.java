package com.bookworm.promotion.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.promotion.domain.model.GiftPointsAccount;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code promotion.gift_points_account}. */
public interface GiftPointsAccountRepository extends BaseRepository<GiftPointsAccount> {

    /** Loads the member's row with {@code SELECT ... FOR UPDATE}; waits for a competing lock holder (bound the wait with PostgreSQL {@code lock_timeout}). Call inside a transaction. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from GiftPointsAccount e where e.memberId = :memberId")
    Optional<GiftPointsAccount> lockByMemberId(@Param("memberId") UUID memberId);

    /** Unique lookup, index {@code uq_gift_points_account_member}. */
    Optional<GiftPointsAccount> findByMemberId(UUID memberId);

    /** Unique lookup, index {@code uq_gift_points_account_member}. */
    boolean existsByMemberId(UUID memberId);
}
