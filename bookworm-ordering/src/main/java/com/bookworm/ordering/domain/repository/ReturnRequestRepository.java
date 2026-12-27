package com.bookworm.ordering.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.ordering.domain.model.ReturnRequest;
import com.bookworm.ordering.domain.model.ReturnStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code ordering.return_request}. */
public interface ReturnRequestRepository extends BaseRepository<ReturnRequest> {

    /** Unique lookup, index {@code uq_return_request_number}. */
    Optional<ReturnRequest> findByRequestNumber(String requestNumber);

    /** Unique lookup, index {@code uq_return_request_number}. */
    boolean existsByRequestNumber(String requestNumber);

    /** Index {@code ix_return_request_order_id}. */
    Page<ReturnRequest> findByCustomerOrderId(UUID customerOrderId, Pageable pageable);

    /** Index {@code ix_return_request_order_id}. */
    List<ReturnRequest> findByCustomerOrderId(UUID customerOrderId);

    /** Index {@code ix_return_request_reason_id}. */
    Page<ReturnRequest> findByReasonId(UUID reasonId, Pageable pageable);

    /** Index {@code ix_return_request_reason_id}. */
    List<ReturnRequest> findByReasonId(UUID reasonId);

    /** Index {@code ix_return_request_status}. */
    Page<ReturnRequest> findByStatus(ReturnStatus status, Pageable pageable);

    /** Index {@code ix_return_request_status}. */
    List<ReturnRequest> findByStatus(ReturnStatus status);

    /** Loads the aggregate with its owned collections in one query. */
    @EntityGraph(attributePaths = {"lines"})
    Optional<ReturnRequest> findWithDetailsById(UUID id);
}
