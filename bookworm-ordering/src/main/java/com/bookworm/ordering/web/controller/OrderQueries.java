package com.bookworm.ordering.web.controller;

import com.bookworm.ordering.application.query.OrderQuery;
import com.bookworm.platform.web.DateRanges;
import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;

/** Builds the {@link OrderQuery} of the order list from its query parameters. */
final class OrderQueries {

    private OrderQueries() {
    }

    static OrderQuery of(List<String> statuses, LocalDate from, LocalDate to, String orderNumber, UUID memberId,
                         String sort) {
        DateRanges.requireOrdered(from, to);
        return new OrderQuery(statuses == null ? null : new LinkedHashSet<>(statuses), DateRanges.start(from),
                DateRanges.end(to), orderNumber, memberId, sort);
    }
}
