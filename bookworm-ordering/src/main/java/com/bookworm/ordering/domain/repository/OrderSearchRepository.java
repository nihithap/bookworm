package com.bookworm.ordering.domain.repository;

import com.bookworm.ordering.domain.model.CustomerOrder;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/**
 * Search port for orders. Kept apart from the Spring Data repository: it is implemented in {@code infrastructure.persistence}
 * and injected next to the repository.
 */
public interface OrderSearchRepository {

    /** Orders matching all given filters; ordering comes from {@code pageable}. */
    Page<CustomerOrder> search(OrderSearchCriteria criteria, Pageable pageable);
}
