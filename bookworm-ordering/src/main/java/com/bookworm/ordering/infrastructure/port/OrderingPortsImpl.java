package com.bookworm.ordering.infrastructure.port;

import com.bookworm.contracts.port.OrderingPorts.OrderLineView;
import com.bookworm.contracts.port.OrderingPorts.OrderQueryPort;
import com.bookworm.contracts.port.OrderingPorts.OrderView;
import com.bookworm.contracts.port.OrderingPorts.PurchaseVerificationPort;
import com.bookworm.contracts.port.OrderingPorts.ReturnLineView;
import com.bookworm.contracts.port.OrderingPorts.ReturnView;
import com.bookworm.ordering.application.service.OrderAssembler;
import com.bookworm.ordering.domain.model.CustomerOrder;
import com.bookworm.ordering.domain.model.FulfilmentType;
import com.bookworm.ordering.domain.model.OrderStatus;
import com.bookworm.ordering.domain.model.ReturnRequest;
import com.bookworm.ordering.domain.repository.CustomerOrderRepository;
import com.bookworm.ordering.domain.repository.ReturnRequestRepository;
import jakarta.persistence.EntityManager;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Read-only views of orders and returns for the payment, fulfilment and review modules. */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OrderingPortsImpl implements OrderQueryPort, PurchaseVerificationPort {

    private final CustomerOrderRepository orders;
    private final ReturnRequestRepository returns;
    private final OrderAssembler assembler;
    private final EntityManager em;

    @Override
    public Optional<OrderView> findOrder(UUID orderId) {
        return orders.findById(orderId).map(this::view);
    }

    @Override
    public Optional<ReturnView> findReturn(UUID returnId) {
        return returns.findById(returnId).map((ReturnRequest r) -> new ReturnView(r.getId(), r.getRequestNumber(),
                r.getCustomerOrder().getId(), r.getCustomerOrder().getMemberId(), r.getStatus().name(),
                r.getLines().stream().map(l -> new ReturnLineView(l.getId(), l.getOrderLine().getId(), l.getQuantity())).toList()));
    }

    @Override
    public Map<UUID, UUID> orderIdsOfLines(Collection<UUID> orderLineIds) {
        Map<UUID, UUID> result = new HashMap<>();
        if (orderLineIds == null || orderLineIds.isEmpty()) {
            return result;
        }
        em.createQuery("select l.id, l.customerOrder.id from OrderLine l where l.id in :ids", Object[].class)
                .setParameter("ids", orderLineIds).getResultList()
                .forEach(row -> result.put((UUID) row[0], (UUID) row[1]));
        return result;
    }

    @Override
    public Optional<UUID> deliveredOrderWithBook(UUID memberId, UUID bookId) {
        List<UUID> ids = em.createQuery("""
                select o.id from CustomerOrder o
                 where o.memberId = :member and o.status in :statuses
                   and exists (select 1 from OrderLine l where l.customerOrder = o and l.bookId = :book)
                 order by o.createdAt desc""", UUID.class)
                .setParameter("member", memberId)
                .setParameter("statuses", List.of(OrderStatus.DELIVERED, OrderStatus.COMPLETED))
                .setParameter("book", bookId)
                .setMaxResults(1)
                .getResultList();
        return ids.stream().findFirst();
    }

    private OrderView view(CustomerOrder o) {
        UUID addressId = o.getCheckoutSession() == null ? null : o.getCheckoutSession().getShippingAddressId();
        List<OrderLineView> lines = o.getLines().stream().sorted(Comparator.comparingInt(l -> l.getLineNumber()))
                .map(l -> new OrderLineView(l.getId(), l.getEditionId(), l.getBookId(), l.getTitleSnapshot(),
                        l.getIsbn13Snapshot(), l.getFulfilmentType() == FulfilmentType.DIGITAL, l.getQuantity(),
                        l.getUnitPriceAmount())).toList();
        return new OrderView(o.getId(), o.getOrderNumber(), o.getMemberId(), o.getStoreId(), o.getCurrencyId(),
                o.getStatus().name(), assembler.total(o), o.getShippingMethodId(), addressId, lines);
    }
}
