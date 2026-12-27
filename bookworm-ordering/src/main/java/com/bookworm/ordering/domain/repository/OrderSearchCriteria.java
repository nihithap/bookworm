package com.bookworm.ordering.domain.repository;

import com.bookworm.ordering.domain.model.OrderStatus;
import lombok.Builder;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/**
 * Filters for listing orders (customer order history and back-office search). Every field is optional.
 *
 * @param memberId    orders placed by this member
 * @param storeId     orders placed in this store
 * @param statuses    order is in any of these statuses
 * @param orderNumber order number contains this text (case-insensitive)
 * @param createdFrom order was created at or after this instant
 * @param createdTo   order was created before this instant (exclusive)
 */
@Builder(toBuilder = true)
public record OrderSearchCriteria(
        UUID memberId,
        UUID storeId,
        Set<OrderStatus> statuses,
        String orderNumber,
        Instant createdFrom,
        Instant createdTo) {

    public OrderSearchCriteria {
        if (createdFrom != null && createdTo != null && createdFrom.isAfter(createdTo)) {
            throw new IllegalArgumentException("createdFrom must not be after createdTo");
        }
    }
}
