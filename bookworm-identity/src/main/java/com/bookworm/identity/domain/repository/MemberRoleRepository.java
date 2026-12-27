package com.bookworm.identity.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.identity.domain.model.MemberRole;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.UUID;

/** Soft-deletable persistence for {@code identity.member_role}. */
public interface MemberRoleRepository extends BaseRepository<MemberRole> {

    /** Index {@code ix_member_role_role_id}. */
    Page<MemberRole> findByRoleId(UUID roleId, Pageable pageable);

    /** Index {@code ix_member_role_role_id}. */
    List<MemberRole> findByRoleId(UUID roleId);

    /** Index {@code ix_member_role_store_id}. */
    Page<MemberRole> findByStoreId(UUID storeId, Pageable pageable);

    /** Index {@code ix_member_role_store_id}. */
    List<MemberRole> findByStoreId(UUID storeId);
}
