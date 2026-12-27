package com.bookworm.store.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.store.domain.model.StorePolicy;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.UUID;

/** Soft-deletable persistence for {@code store.store_policy}. */
public interface StorePolicyRepository extends BaseRepository<StorePolicy> {

    /** Index {@code ix_store_policy_store_effective}. */
    Page<StorePolicy> findByStoreId(UUID storeId, Pageable pageable);

    /** Index {@code ix_store_policy_store_effective}. */
    List<StorePolicy> findByStoreId(UUID storeId);
}
