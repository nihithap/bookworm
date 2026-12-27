package com.bookworm.fulfilment.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.fulfilment.domain.model.ShipmentItem;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code fulfilment.shipment_item}. */
public interface ShipmentItemRepository extends BaseRepository<ShipmentItem> {

    /** Unique lookup, index {@code uq_shipment_item}. */
    Optional<ShipmentItem> findByShipmentIdAndOrderLineId(UUID shipmentId, UUID orderLineId);

    /** Unique lookup, index {@code uq_shipment_item}. */
    boolean existsByShipmentIdAndOrderLineId(UUID shipmentId, UUID orderLineId);

    /** Index {@code ix_shipment_item_order_line_id}. */
    Page<ShipmentItem> findByOrderLineId(UUID orderLineId, Pageable pageable);

    /** Index {@code ix_shipment_item_order_line_id}. */
    List<ShipmentItem> findByOrderLineId(UUID orderLineId);
}
