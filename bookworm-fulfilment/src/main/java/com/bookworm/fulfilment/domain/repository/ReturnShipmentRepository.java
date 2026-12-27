package com.bookworm.fulfilment.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.fulfilment.domain.model.ReturnShipment;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code fulfilment.return_shipment}. */
public interface ReturnShipmentRepository extends BaseRepository<ReturnShipment> {

    /** Unique lookup, index {@code uq_return_shipment_carrier_tracking}. */
    Optional<ReturnShipment> findByCarrierIdAndTrackingNumber(UUID carrierId, String trackingNumber);

    /** Unique lookup, index {@code uq_return_shipment_carrier_tracking}. */
    boolean existsByCarrierIdAndTrackingNumber(UUID carrierId, String trackingNumber);

    /** Unique lookup, index {@code uq_return_shipment_number}. */
    Optional<ReturnShipment> findByReturnShipmentNumber(String returnShipmentNumber);

    /** Unique lookup, index {@code uq_return_shipment_number}. */
    boolean existsByReturnShipmentNumber(String returnShipmentNumber);

    /** Unique lookup, index {@code uq_return_shipment_request}. */
    Optional<ReturnShipment> findByReturnRequestId(UUID returnRequestId);

    /** Unique lookup, index {@code uq_return_shipment_request}. */
    boolean existsByReturnRequestId(UUID returnRequestId);

    /** Index {@code ix_return_shipment_carrier_id}. */
    Page<ReturnShipment> findByCarrierId(UUID carrierId, Pageable pageable);

    /** Index {@code ix_return_shipment_carrier_id}. */
    List<ReturnShipment> findByCarrierId(UUID carrierId);

    /** Loads the aggregate with its owned collections in one query. */
    @EntityGraph(attributePaths = {"items"})
    Optional<ReturnShipment> findWithDetailsById(UUID id);
}
