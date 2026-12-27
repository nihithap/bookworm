package com.bookworm.identity.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.identity.domain.model.AuthSession;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code identity.auth_session}. */
public interface AuthSessionRepository extends BaseRepository<AuthSession> {

    /** The member's live (not revoked, not expired) sessions. */
    List<AuthSession> findByMemberIdAndRevokedAtIsNullAndExpiresAtAfter(UUID memberId, Instant now);

    /** Unique lookup, index {@code uq_auth_session_refresh_token}. */
    Optional<AuthSession> findByRefreshTokenHash(String refreshTokenHash);

    /** Unique lookup, index {@code uq_auth_session_refresh_token}. */
    boolean existsByRefreshTokenHash(String refreshTokenHash);

    /** Index {@code ix_auth_session_member_active}. */
    Page<AuthSession> findByMemberId(UUID memberId, Pageable pageable);

    /** Index {@code ix_auth_session_member_active}. */
    List<AuthSession> findByMemberId(UUID memberId);
}
