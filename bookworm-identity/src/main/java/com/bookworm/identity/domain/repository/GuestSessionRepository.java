package com.bookworm.identity.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.identity.domain.model.GuestSession;
import com.bookworm.identity.domain.model.GuestSessionStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code identity.guest_session}. */
public interface GuestSessionRepository extends BaseRepository<GuestSession> {

    /** Guest sessions expired before {@code threshold} that are still in the given status. */
    Page<GuestSession> findByStatusAndExpiresAtBefore(GuestSessionStatus status, Instant threshold, Pageable pageable);

    /** Unique lookup, index {@code uq_guest_session_token}. */
    Optional<GuestSession> findByTokenHash(String tokenHash);

    /** Unique lookup, index {@code uq_guest_session_token}. */
    boolean existsByTokenHash(String tokenHash);

    /** Index {@code ix_guest_session_active_expiry}. */
    Page<GuestSession> findByExpiresAtBefore(Instant expiresAt, Pageable pageable);

    /** Index {@code ix_guest_session_active_expiry}. */
    List<GuestSession> findByExpiresAtBefore(Instant expiresAt);

    /** Index {@code ix_guest_session_converted_member_id}. */
    Page<GuestSession> findByConvertedMemberId(UUID convertedMemberId, Pageable pageable);

    /** Index {@code ix_guest_session_converted_member_id}. */
    List<GuestSession> findByConvertedMemberId(UUID convertedMemberId);
}
