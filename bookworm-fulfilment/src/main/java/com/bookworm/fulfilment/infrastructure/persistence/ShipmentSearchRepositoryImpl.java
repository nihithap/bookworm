package com.bookworm.fulfilment.infrastructure.persistence;

import com.bookworm.common.persistence.SpecificationSearchSupport;
import com.bookworm.fulfilment.domain.model.Shipment;
import com.bookworm.fulfilment.domain.repository.ShipmentSearchCriteria;
import com.bookworm.fulfilment.domain.repository.ShipmentSearchRepository;
import jakarta.persistence.EntityManager;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Adapter for the search port: runs the criteria as a JPA {@code Specification}. */
@Component
@Transactional(readOnly = true)
class ShipmentSearchRepositoryImpl extends SpecificationSearchSupport<Shipment> implements ShipmentSearchRepository {

    ShipmentSearchRepositoryImpl(EntityManager entityManager) {
        super(Shipment.class, entityManager);
    }

    @Override
    public Page<Shipment> search(ShipmentSearchCriteria criteria, Pageable pageable) {
        return findAll(ShipmentSpecifications.matching(criteria), pageable);
    }
}
