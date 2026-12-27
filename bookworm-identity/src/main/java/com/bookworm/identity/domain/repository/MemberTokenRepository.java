package com.bookworm.identity.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.identity.domain.model.MemberToken;
import com.bookworm.identity.domain.model.MemberTokenTokenType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code identity.member_token}. */
public interface MemberTokenRepository extends BaseRepository<MemberToken> {

    /** Unique lookup, index {@code uq_member_token_hash}. */
    Optional<MemberToken> findByTokenHash(String tokenHash);

    /** Unique lookup, index {@code uq_member_token_hash}. */
    boolean existsByTokenHash(String tokenHash);

    /** Index {@code ix_member_token_member_open}. */
    Page<MemberToken> findByMemberIdAndTokenType(UUID memberId, MemberTokenTokenType tokenType, Pageable pageable);

    /** Index {@code ix_member_token_member_open}. */
    List<MemberToken> findByMemberIdAndTokenType(UUID memberId, MemberTokenTokenType tokenType);
}
