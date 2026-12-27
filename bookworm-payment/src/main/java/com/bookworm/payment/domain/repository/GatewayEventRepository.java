package com.bookworm.payment.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.payment.domain.model.GatewayEvent;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code payment.gateway_event}. */
public interface GatewayEventRepository extends BaseRepository<GatewayEvent> {

    /** Unique lookup, index {@code uq_gateway_event_external}. */
    Optional<GatewayEvent> findByGatewayIdAndExternalEventId(UUID gatewayId, String externalEventId);

    /** Unique lookup, index {@code uq_gateway_event_external}. */
    boolean existsByGatewayIdAndExternalEventId(UUID gatewayId, String externalEventId);

    /** Index {@code ix_gateway_event_attempt_id}. */
    Page<GatewayEvent> findByPaymentAttemptId(UUID paymentAttemptId, Pageable pageable);

    /** Index {@code ix_gateway_event_attempt_id}. */
    List<GatewayEvent> findByPaymentAttemptId(UUID paymentAttemptId);

    /** Index {@code ix_gateway_event_queue}. */
    Page<GatewayEvent> findByReceivedAtBefore(Instant receivedAt, Pageable pageable);

    /** Index {@code ix_gateway_event_queue}. */
    List<GatewayEvent> findByReceivedAtBefore(Instant receivedAt);
}
