package com.bookworm.identity.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.identity.domain.model.Address;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.UUID;

/** Soft-deletable persistence for {@code identity.address}. */
public interface AddressRepository extends BaseRepository<Address> {

    /** Index {@code ix_address_member_id}. */
    Page<Address> findByMemberId(UUID memberId, Pageable pageable);

    /** Index {@code ix_address_member_id}. */
    List<Address> findByMemberId(UUID memberId);

    /** Index {@code ix_address_postal_area_id}. */
    Page<Address> findByPostalAreaId(UUID postalAreaId, Pageable pageable);

    /** Index {@code ix_address_postal_area_id}. */
    List<Address> findByPostalAreaId(UUID postalAreaId);
}
