package com.bookworm.ordering.application.query;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/**
 * Filters of the order list (OR1). Every field is optional.
 *
 * @param statuses    order status names
 * @param memberId    honoured for SUPPORT only; members always see their own orders
 * @param sort        {@code createdAt,desc} (default) or {@code createdAt,asc}
 */
public record OrderQuery(Set<String> statuses, Instant from, Instant to, String orderNumber, UUID memberId,
                         String sort) {

    public static OrderQuery empty() {
        return new OrderQuery(null, null, null, null, null, null);
    }
}
