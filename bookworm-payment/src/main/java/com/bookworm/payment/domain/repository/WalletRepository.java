package com.bookworm.payment.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.payment.domain.model.Wallet;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code payment.wallet}. */
public interface WalletRepository extends BaseRepository<Wallet> {

    /** Loads the member's wallet in a currency with {@code SELECT ... FOR UPDATE}; waits for a competing lock holder (bound the wait with PostgreSQL {@code lock_timeout}). Call inside a transaction. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from Wallet e where e.memberId = :memberId and e.currencyId = :currencyId")
    Optional<Wallet> lockByMemberIdAndCurrencyId(@Param("memberId") UUID memberId, @Param("currencyId") UUID currencyId);

    /** Unique lookup, index {@code uq_wallet_member_currency}. */
    Optional<Wallet> findByMemberIdAndCurrencyId(UUID memberId, UUID currencyId);

    /** Unique lookup, index {@code uq_wallet_member_currency}. */
    boolean existsByMemberIdAndCurrencyId(UUID memberId, UUID currencyId);

    /** Index {@code ix_wallet_currency_id}. */
    Page<Wallet> findByCurrencyId(UUID currencyId, Pageable pageable);

    /** Index {@code ix_wallet_currency_id}. */
    List<Wallet> findByCurrencyId(UUID currencyId);
}
