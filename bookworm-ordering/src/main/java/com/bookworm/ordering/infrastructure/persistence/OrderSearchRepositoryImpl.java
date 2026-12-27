package com.bookworm.ordering.infrastructure.persistence;

import com.bookworm.common.persistence.SpecificationSearchSupport;
import com.bookworm.ordering.domain.model.CustomerOrder;
import com.bookworm.ordering.domain.repository.OrderSearchCriteria;
import com.bookworm.ordering.domain.repository.OrderSearchRepository;
import jakarta.persistence.EntityManager;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Adapter for the search port: runs the criteria as a JPA {@code Specification}. */
@Component
@Transactional(readOnly = true)
class OrderSearchRepositoryImpl extends SpecificationSearchSupport<CustomerOrder> implements OrderSearchRepository {

    OrderSearchRepositoryImpl(EntityManager entityManager) {
        super(CustomerOrder.class, entityManager);
    }

    @Override
    public Page<CustomerOrder> search(OrderSearchCriteria criteria, Pageable pageable) {
        return findAll(OrderSpecifications.matching(criteria), pageable);
    }
}
