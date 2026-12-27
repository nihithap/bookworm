package com.bookworm.fulfilment.domain.repository;

import com.bookworm.fulfilment.domain.model.Shipment;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/**
 * Search port for shipments. Kept apart from the Spring Data repository: it is implemented in {@code infrastructure.persistence}
 * and injected next to the repository.
 */
public interface ShipmentSearchRepository {

    /** Shipments matching all given filters; ordering comes from {@code pageable}. */
    Page<Shipment> search(ShipmentSearchCriteria criteria, Pageable pageable);
}
