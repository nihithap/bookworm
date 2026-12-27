package com.bookworm.fulfilment.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.fulfilment.domain.model.Shipment;
import com.bookworm.fulfilment.domain.model.ShipmentStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code fulfilment.shipment}. */
public interface ShipmentRepository extends BaseRepository<Shipment> {

    /** Unique lookup, index {@code uq_shipment_carrier_tracking}. */
    Optional<Shipment> findByCarrierIdAndTrackingNumber(UUID carrierId, String trackingNumber);

    /** Unique lookup, index {@code uq_shipment_carrier_tracking}. */
    boolean existsByCarrierIdAndTrackingNumber(UUID carrierId, String trackingNumber);

    /** Unique lookup, index {@code uq_shipment_number}. */
    Optional<Shipment> findByShipmentNumber(String shipmentNumber);

    /** Unique lookup, index {@code uq_shipment_number}. */
    boolean existsByShipmentNumber(String shipmentNumber);

    /** Index {@code ix_shipment_carrier_id}. */
    Page<Shipment> findByCarrierId(UUID carrierId, Pageable pageable);

    /** Index {@code ix_shipment_carrier_id}. */
    List<Shipment> findByCarrierId(UUID carrierId);

    /** Index {@code ix_shipment_method_id}. */
    Page<Shipment> findByShippingMethodId(UUID shippingMethodId, Pageable pageable);

    /** Index {@code ix_shipment_method_id}. */
    List<Shipment> findByShippingMethodId(UUID shippingMethodId);

    /** Index {@code ix_shipment_open}. */
    Page<Shipment> findByStatus(ShipmentStatus status, Pageable pageable);

    /** Index {@code ix_shipment_open}. */
    List<Shipment> findByStatus(ShipmentStatus status);

    /** Index {@code ix_shipment_order_id}. */
    Page<Shipment> findByOrderId(UUID orderId, Pageable pageable);

    /** Index {@code ix_shipment_order_id}. */
    List<Shipment> findByOrderId(UUID orderId);

    /** Loads the aggregate with its owned collections in one query. */
    @EntityGraph(attributePaths = {"items"})
    Optional<Shipment> findWithDetailsById(UUID id);
}
