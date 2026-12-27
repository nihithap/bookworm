package com.bookworm.fulfilment.domain.repository;

import com.bookworm.common.persistence.AppendOnlyRepository;
import com.bookworm.fulfilment.domain.model.TrackingEvent;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Append-only (insert and read) persistence for {@code fulfilment.tracking_event}. */
public interface TrackingEventRepository extends AppendOnlyRepository<TrackingEvent> {

    /** Unique lookup, index {@code uq_tracking_event_carrier}. */
    Optional<TrackingEvent> findByShipmentIdAndCarrierStatusCodeAndOccurredAt(UUID shipmentId, String carrierStatusCode, Instant occurredAt);

    /** Unique lookup, index {@code uq_tracking_event_carrier}. */
    boolean existsByShipmentIdAndCarrierStatusCodeAndOccurredAt(UUID shipmentId, String carrierStatusCode, Instant occurredAt);

    /** Index {@code ix_tracking_event_timeline}. */
    Page<TrackingEvent> findByShipmentId(UUID shipmentId, Pageable pageable);
}
