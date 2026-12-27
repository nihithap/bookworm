package com.bookworm.ordering.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.ordering.domain.model.ReturnLine;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code ordering.return_line}. */
public interface ReturnLineRepository extends BaseRepository<ReturnLine> {

    /** Unique lookup, index {@code uq_return_line}. */
    Optional<ReturnLine> findByReturnRequestIdAndOrderLineId(UUID returnRequestId, UUID orderLineId);

    /** Unique lookup, index {@code uq_return_line}. */
    boolean existsByReturnRequestIdAndOrderLineId(UUID returnRequestId, UUID orderLineId);

    /** Index {@code ix_return_line_order_line_id}. */
    Page<ReturnLine> findByOrderLineId(UUID orderLineId, Pageable pageable);

    /** Index {@code ix_return_line_order_line_id}. */
    List<ReturnLine> findByOrderLineId(UUID orderLineId);
}
