package com.bookworm.ordering.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.ordering.domain.model.ReturnReason;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.Optional;

/** Soft-deletable persistence for {@code ordering.return_reason}. */
public interface ReturnReasonRepository extends BaseRepository<ReturnReason> {

    /** Unique lookup, index {@code uq_return_reason_code}. */
    Optional<ReturnReason> findByCode(String code);

    /** Unique lookup, index {@code uq_return_reason_code}. */
    boolean existsByCode(String code);
}
