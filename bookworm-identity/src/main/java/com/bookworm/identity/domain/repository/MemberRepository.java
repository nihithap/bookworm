package com.bookworm.identity.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.identity.domain.model.Member;
import com.bookworm.identity.domain.model.MemberStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code identity.member}. */
public interface MemberRepository extends BaseRepository<Member> {

    /** Unique lookup, index {@code uq_member_email}. */
    Optional<Member> findByEmail(String email);

    /** Unique lookup, index {@code uq_member_email}. */
    boolean existsByEmail(String email);

    /** Unique lookup, index {@code uq_member_phone}. */
    Optional<Member> findByPhone(String phone);

    /** Unique lookup, index {@code uq_member_phone}. */
    boolean existsByPhone(String phone);

    /** Index {@code ix_member_preferred_language_id}. */
    Page<Member> findByPreferredLanguageId(UUID preferredLanguageId, Pageable pageable);

    /** Index {@code ix_member_preferred_language_id}. */
    List<Member> findByPreferredLanguageId(UUID preferredLanguageId);

    /** Index {@code ix_member_status}. */
    Page<Member> findByStatus(MemberStatus status, Pageable pageable);

    /** Index {@code ix_member_status}. */
    List<Member> findByStatus(MemberStatus status);

    /** Loads the aggregate with its owned collections in one query. */
    @EntityGraph(attributePaths = {"addresses", "roles", "entitlements"})
    Optional<Member> findWithDetailsById(UUID id);
}
