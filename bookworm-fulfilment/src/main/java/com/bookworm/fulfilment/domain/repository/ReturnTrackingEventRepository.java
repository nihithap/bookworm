package com.bookworm.fulfilment.domain.repository;

import com.bookworm.common.persistence.AppendOnlyRepository;
import com.bookworm.fulfilment.domain.model.ReturnTrackingEvent;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.UUID;

/** Append-only (insert and read) persistence for {@code fulfilment.return_tracking_event}. */
public interface ReturnTrackingEventRepository extends AppendOnlyRepository<ReturnTrackingEvent> {

    /** Index {@code ix_return_tracking_event_timeline}. */
    Page<ReturnTrackingEvent> findByReturnShipmentId(UUID returnShipmentId, Pageable pageable);
}
