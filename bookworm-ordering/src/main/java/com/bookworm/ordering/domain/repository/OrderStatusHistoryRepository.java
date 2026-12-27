package com.bookworm.ordering.domain.repository;

import com.bookworm.common.persistence.AppendOnlyRepository;
import com.bookworm.ordering.domain.model.OrderStatusHistory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.UUID;

/** Append-only (insert and read) persistence for {@code ordering.order_status_history}. */
public interface OrderStatusHistoryRepository extends AppendOnlyRepository<OrderStatusHistory> {

    /** Index {@code ix_order_status_history_order}. */
    Page<OrderStatusHistory> findByCustomerOrderId(UUID customerOrderId, Pageable pageable);
}
