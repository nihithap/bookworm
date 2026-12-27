package com.bookworm.engagement.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.engagement.domain.model.AuthorFollow;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code engagement.author_follow}. */
public interface AuthorFollowRepository extends BaseRepository<AuthorFollow> {

    /** Unique lookup, index {@code uq_author_follow}. */
    Optional<AuthorFollow> findByMemberIdAndAuthorId(UUID memberId, UUID authorId);

    /** Unique lookup, index {@code uq_author_follow}. */
    boolean existsByMemberIdAndAuthorId(UUID memberId, UUID authorId);

    /** Index {@code ix_author_follow_author_id}. */
    Page<AuthorFollow> findByAuthorId(UUID authorId, Pageable pageable);

    /** Index {@code ix_author_follow_author_id}. */
    List<AuthorFollow> findByAuthorId(UUID authorId);
}
