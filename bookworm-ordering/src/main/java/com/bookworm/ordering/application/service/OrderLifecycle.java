package com.bookworm.ordering.application.service;

import com.bookworm.ordering.domain.model.CustomerOrder;
import com.bookworm.ordering.domain.model.OrderStatus;
import com.bookworm.ordering.domain.model.OrderStatusHistory;
import com.bookworm.ordering.domain.model.ReturnRequest;
import com.bookworm.ordering.domain.model.ReturnStatus;
import com.bookworm.ordering.domain.model.ReturnStatusHistory;
import com.bookworm.ordering.domain.repository.CustomerOrderRepository;
import com.bookworm.ordering.domain.repository.OrderStatusHistoryRepository;
import com.bookworm.ordering.domain.repository.ReturnRequestRepository;
import com.bookworm.ordering.domain.repository.ReturnStatusHistoryRepository;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * The only place that changes an order's or a return's status. Every change writes an append-only history row.
 * A move that the state machine does not allow is refused ({@code false}) instead of throwing, because most
 * callers are event listeners that must not break the publisher's transaction.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OrderLifecycle {

    private static final Map<OrderStatus, Set<OrderStatus>> ORDER_MOVES = Map.ofEntries(
            Map.entry(OrderStatus.CREATED, EnumSet.of(OrderStatus.PAYMENT_PENDING, OrderStatus.PAYMENT_FAILED,
                    OrderStatus.CONFIRMED, OrderStatus.CANCELLED)),
            Map.entry(OrderStatus.PAYMENT_PENDING, EnumSet.of(OrderStatus.PAYMENT_FAILED, OrderStatus.CONFIRMED,
                    OrderStatus.CANCELLED)),
            Map.entry(OrderStatus.PAYMENT_FAILED, EnumSet.of(OrderStatus.PAYMENT_PENDING, OrderStatus.CONFIRMED,
                    OrderStatus.CANCELLED)),
            Map.entry(OrderStatus.CONFIRMED, EnumSet.of(OrderStatus.SHIPPED, OrderStatus.DELIVERED, OrderStatus.CANCELLED)),
            Map.entry(OrderStatus.SHIPPED, EnumSet.of(OrderStatus.DELIVERED)),
            Map.entry(OrderStatus.DELIVERED, EnumSet.of(OrderStatus.COMPLETED, OrderStatus.RETURN_REQUESTED,
                    OrderStatus.REFUNDED)),
            Map.entry(OrderStatus.COMPLETED, EnumSet.of(OrderStatus.REFUNDED)),
            Map.entry(OrderStatus.RETURN_REQUESTED, EnumSet.of(OrderStatus.DELIVERED, OrderStatus.RETURNED,
                    OrderStatus.REFUNDED)),
            Map.entry(OrderStatus.RETURNED, EnumSet.of(OrderStatus.DELIVERED, OrderStatus.REFUNDED)));

    private static final Map<ReturnStatus, Set<ReturnStatus>> RETURN_MOVES = Map.of(
            ReturnStatus.REQUESTED, EnumSet.of(ReturnStatus.APPROVED, ReturnStatus.REJECTED),
            ReturnStatus.APPROVED, EnumSet.of(ReturnStatus.PICKUP_SCHEDULED, ReturnStatus.IN_TRANSIT,
                    ReturnStatus.RECEIVED, ReturnStatus.COMPLETED),
            ReturnStatus.PICKUP_SCHEDULED, EnumSet.of(ReturnStatus.IN_TRANSIT, ReturnStatus.RECEIVED,
                    ReturnStatus.COMPLETED),
            ReturnStatus.IN_TRANSIT, EnumSet.of(ReturnStatus.RECEIVED, ReturnStatus.COMPLETED),
            ReturnStatus.RECEIVED, EnumSet.of(ReturnStatus.COMPLETED));

    private final CustomerOrderRepository orders;
    private final OrderStatusHistoryRepository orderHistory;
    private final ReturnRequestRepository returns;
    private final ReturnStatusHistoryRepository returnHistory;

    public boolean canMove(OrderStatus from, OrderStatus to) {
        return ORDER_MOVES.getOrDefault(from, Set.of()).contains(to);
    }

    /** Records the first status of a new order (no previous status). */
    public void recordCreated(CustomerOrder order, String reason) {
        append(order, null, order.getStatus(), reason);
    }

    /** @return true when the order moved; false (and a log line) when the move is not allowed from its status */
    public boolean move(CustomerOrder order, OrderStatus to, String reason) {
        OrderStatus from = order.getStatus();
        if (from == to) {
            return false;
        }
        if (!canMove(from, to)) {
            log.warn("Order {} cannot move {} -> {}", order.getId(), from, to);
            return false;
        }
        order.setStatus(to);
        orders.saveAndFlush(order);
        append(order, from, to, reason);
        log.info("Order {} {} -> {}", order.getId(), from, to);
        return true;
    }

    public boolean move(ReturnRequest request, ReturnStatus to, String reason) {
        ReturnStatus from = request.getStatus();
        if (from == to) {
            return false;
        }
        if (!RETURN_MOVES.getOrDefault(from, Set.of()).contains(to)) {
            log.warn("Return {} cannot move {} -> {}", request.getId(), from, to);
            return false;
        }
        request.setStatus(to);
        returns.saveAndFlush(request);
        ReturnStatusHistory h = new ReturnStatusHistory();
        h.setReturnRequest(request);
        h.setFromStatus(from.name());
        h.setToStatus(to.name());
        h.setReason(reason);
        returnHistory.save(h);
        log.info("Return {} {} -> {}", request.getId(), from, to);
        return true;
    }

    public void recordCreated(ReturnRequest request) {
        ReturnStatusHistory h = new ReturnStatusHistory();
        h.setReturnRequest(request);
        h.setToStatus(request.getStatus().name());
        returnHistory.save(h);
    }

    private void append(CustomerOrder order, OrderStatus from, OrderStatus to, String reason) {
        OrderStatusHistory h = new OrderStatusHistory();
        h.setCustomerOrder(order);
        h.setFromStatus(from == null ? null : from.name());
        h.setToStatus(to.name());
        h.setReason(reason);
        orderHistory.save(h);
    }
}
