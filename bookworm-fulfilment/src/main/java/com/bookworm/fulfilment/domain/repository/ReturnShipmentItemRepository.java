package com.bookworm.fulfilment.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.fulfilment.domain.model.ReturnShipmentItem;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code fulfilment.return_shipment_item}. */
public interface ReturnShipmentItemRepository extends BaseRepository<ReturnShipmentItem> {

    /** Unique lookup, index {@code uq_return_shipment_item}. */
    Optional<ReturnShipmentItem> findByReturnShipmentIdAndReturnLineId(UUID returnShipmentId, UUID returnLineId);

    /** Unique lookup, index {@code uq_return_shipment_item}. */
    boolean existsByReturnShipmentIdAndReturnLineId(UUID returnShipmentId, UUID returnLineId);

    /** Index {@code ix_return_shipment_item_line_id}. */
    Page<ReturnShipmentItem> findByReturnLineId(UUID returnLineId, Pageable pageable);

    /** Index {@code ix_return_shipment_item_line_id}. */
    List<ReturnShipmentItem> findByReturnLineId(UUID returnLineId);
}
