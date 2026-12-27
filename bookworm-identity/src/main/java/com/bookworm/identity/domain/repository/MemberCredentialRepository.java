package com.bookworm.identity.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.identity.domain.model.MemberCredential;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code identity.member_credential}. */
public interface MemberCredentialRepository extends BaseRepository<MemberCredential> {

    /** Unique lookup, index {@code uq_member_credential_member}. */
    Optional<MemberCredential> findByMemberId(UUID memberId);

    /** Unique lookup, index {@code uq_member_credential_member}. */
    boolean existsByMemberId(UUID memberId);
}
