package com.bookworm.ordering.domain.repository;

import com.bookworm.common.persistence.AppendOnlyRepository;
import com.bookworm.ordering.domain.model.ReturnStatusHistory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.UUID;

/** Append-only (insert and read) persistence for {@code ordering.return_status_history}. */
public interface ReturnStatusHistoryRepository extends AppendOnlyRepository<ReturnStatusHistory> {

    /** Index {@code ix_return_status_history_request}. */
    Page<ReturnStatusHistory> findByReturnRequestId(UUID returnRequestId, Pageable pageable);
}
