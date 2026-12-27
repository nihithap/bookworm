package com.bookworm.ordering.infrastructure.persistence;

import com.bookworm.common.persistence.Specs;
import com.bookworm.ordering.domain.model.CustomerOrder;
import com.bookworm.ordering.domain.repository.OrderSearchCriteria;
import org.springframework.data.jpa.domain.Specification;

final class OrderSpecifications {

    private OrderSpecifications() {
    }

    static Specification<CustomerOrder> matching(OrderSearchCriteria c) {
        return Specs.<CustomerOrder>eq("memberId", c.memberId())
                .and(Specs.eq("storeId", c.storeId()))
                .and(Specs.in("status", c.statuses()))
                .and(Specs.containsIgnoreCase("orderNumber", c.orderNumber()))
                .and(Specs.inRange("createdAt", c.createdFrom(), c.createdTo()));
    }
}
