package com.bookworm.catalog.domain.repository;

import com.bookworm.catalog.domain.model.PostalArea;
import com.bookworm.common.persistence.BaseRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code ref.postal_area}. */
public interface PostalAreaRepository extends BaseRepository<PostalArea> {

    /** Unique lookup, index {@code uq_postal_area_state_pincode}. */
    Optional<PostalArea> findByStateIdAndPincode(UUID stateId, String pincode);

    /** Unique lookup, index {@code uq_postal_area_state_pincode}. */
    boolean existsByStateIdAndPincode(UUID stateId, String pincode);

    /** Index {@code ix_postal_area_pincode}. */
    Page<PostalArea> findByPincode(String pincode, Pageable pageable);

    /** Index {@code ix_postal_area_pincode}. */
    List<PostalArea> findByPincode(String pincode);

    /** Index {@code ix_postal_area_state_id}. */
    Page<PostalArea> findByStateId(UUID stateId, Pageable pageable);

    /** Index {@code ix_postal_area_state_id}. */
    List<PostalArea> findByStateId(UUID stateId);
}
