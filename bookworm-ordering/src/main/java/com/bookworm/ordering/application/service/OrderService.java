package com.bookworm.ordering.application.service;

import com.bookworm.api.model.CancelOrderRequest;
import com.bookworm.api.model.ModifyOrderLine;
import com.bookworm.api.model.ModifyOrderRequest;
import com.bookworm.api.model.OrderResponse;
import com.bookworm.api.model.OrderTimelineResponse;
import com.bookworm.api.model.PageOfOrderSummaryResponse;
import com.bookworm.common.error.DomainException;
import com.bookworm.common.error.ErrorCode;
import com.bookworm.common.event.DomainEventPublisher;
import com.bookworm.common.persistence.SortParser;
import com.bookworm.common.persistence.Versions;
import com.bookworm.common.security.CallerPrincipal;
import com.bookworm.contracts.event.Events.OrderCancelled;
import com.bookworm.contracts.port.CatalogQueryPort;
import com.bookworm.contracts.port.CatalogQueryPort.EditionView;
import com.bookworm.contracts.port.FulfilmentPorts.PaymentViewPort;
import com.bookworm.contracts.port.FulfilmentPorts.ShippingOptionView;
import com.bookworm.contracts.port.FulfilmentPorts.ShippingQuotePort;
import com.bookworm.contracts.port.IdentityPorts.AddressView;
import com.bookworm.contracts.port.IdentityPorts.MemberAddressPort;
import com.bookworm.contracts.port.StorePolicyPort;
import com.bookworm.contracts.port.StorePolicyPort.PolicyView;
import com.bookworm.ordering.application.query.OrderQuery;
import com.bookworm.ordering.domain.model.CustomerOrder;
import com.bookworm.ordering.domain.model.FulfilmentType;
import com.bookworm.ordering.domain.model.OrderAddress;
import com.bookworm.ordering.domain.model.OrderAddressType;
import com.bookworm.ordering.domain.model.OrderLine;
import com.bookworm.ordering.domain.model.OrderStatus;
import com.bookworm.ordering.domain.repository.CustomerOrderRepository;
import com.bookworm.ordering.domain.repository.OrderSearchCriteria;
import com.bookworm.ordering.domain.repository.OrderSearchRepository;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Orders (OR1 to OR5). Members see their own orders; SUPPORT sees every order. Anyone else gets 404.
 *
 * <p>An order can be modified (address, line quantities) only before money is involved: status CREATED,
 * PAYMENT_PENDING or PAYMENT_FAILED and every payment FAILED or CANCELLED. Discounts and shipping are not
 * recalculated by a modification; the change is refused when the discounts would exceed the new total.
 * An order can be cancelled until it ships.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class OrderService {

    private static final Set<OrderStatus> EDITABLE = EnumSet.of(OrderStatus.CREATED, OrderStatus.PAYMENT_PENDING,
            OrderStatus.PAYMENT_FAILED);
    private static final Set<OrderStatus> CANCELLABLE = EnumSet.of(OrderStatus.CREATED, OrderStatus.PAYMENT_PENDING,
            OrderStatus.PAYMENT_FAILED, OrderStatus.CONFIRMED);
    private static final Map<String, String> SORTS = Map.of("createdAt", "createdAt");

    private final CustomerOrderRepository orders;
    private final OrderSearchRepository search;
    private final OrderAssembler assembler;
    private final OrderLifecycle lifecycle;
    private final PaymentViewPort payments;
    private final MemberAddressPort addresses;
    private final ShippingQuotePort shipping;
    private final StorePolicyPort storePolicy;
    private final CatalogQueryPort catalog;
    private final DomainEventPublisher events;

    // ------------------------------------------------------------------ OR1, OR2, OR5

    @Transactional(readOnly = true)
    public PageOfOrderSummaryResponse list(CallerPrincipal caller, OrderQuery query, int page, int size) {
        boolean all = isSupport(caller);
        UUID memberId = all ? query.memberId() : caller.requireMember();
        Set<OrderStatus> statuses = query.statuses() == null || query.statuses().isEmpty() ? null
                : query.statuses().stream().map(OrderStatus::valueOf).collect(Collectors.toCollection(() -> EnumSet.noneOf(OrderStatus.class)));
        OrderSearchCriteria criteria = new OrderSearchCriteria(memberId, null, statuses, query.orderNumber(),
                query.from(), query.to());
        Sort sort = SortParser.parse(query.sort(), SORTS, Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by("id")));
        return assembler.summaries(search.search(criteria, PageRequest.of(Math.max(page, 0), clamp(size), sort)));
    }

    @Transactional(readOnly = true)
    public OrderResponse get(CallerPrincipal caller, UUID orderId) {
        return assembler.order(visible(caller, orderId));
    }

    @Transactional(readOnly = true)
    public OrderTimelineResponse timeline(CallerPrincipal caller, UUID orderId) {
        return assembler.timeline(visible(caller, orderId));
    }

    // ------------------------------------------------------------------ OR3

    public OrderResponse modify(CallerPrincipal caller, UUID orderId, ModifyOrderRequest request, Long expectedVersion) {
        CustomerOrder order = lock(caller, orderId);
        Versions.check(order, expectedVersion);
        boolean hasLines = request.lines() != null && !request.lines().isEmpty();
        if (request.shippingAddressId() == null && !hasLines) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "Nothing to change");
        }
        if (!EDITABLE.contains(order.getStatus()) || !noLivePayment(orderId)) {
            throw new DomainException(ErrorCode.ORDER_NOT_MODIFIABLE);
        }
        if (hasLines) {
            changeQuantities(order, request.lines());
        }
        if (request.shippingAddressId() != null) {
            changeAddress(order, request.shippingAddressId());
        }
        if (assembler.total(order).signum() <= 0) {
            throw new DomainException(ErrorCode.ORDER_MODIFICATION_INVALID, "Discounts would exceed the order total");
        }
        orders.saveAndFlush(order);
        log.info("Order {} modified by {}", orderId, caller.logId());
        return assembler.order(order);
    }

    private void changeQuantities(CustomerOrder order, List<ModifyOrderLine> changes) {
        PolicyView policy = storePolicy.forStore(order.getStoreId());
        Map<UUID, OrderLine> byId = order.getLines().stream().collect(Collectors.toMap(OrderLine::getId, l -> l));
        Map<UUID, Integer> wanted = new HashMap<>();
        for (ModifyOrderLine c : changes) {
            if (!byId.containsKey(c.orderLineId())) {
                throw DomainException.of(ErrorCode.ORDER_LINE_NOT_FOUND, "orderLineId", c.orderLineId());
            }
            if (wanted.put(c.orderLineId(), c.quantity()) != null) {
                throw new DomainException(ErrorCode.VALIDATION_FAILED, "A line appears twice");
            }
        }
        Map<UUID, EditionView> editions = catalog.editions(
                wanted.keySet().stream().map(id -> byId.get(id).getEditionId()).toList(), order.getCurrencyId());
        for (Map.Entry<UUID, Integer> e : wanted.entrySet()) {
            OrderLine line = byId.get(e.getKey());
            int qty = e.getValue();
            if (qty < 1 || qty > policy.maxItemQuantityPerLine()
                    || (line.getFulfilmentType() == FulfilmentType.DIGITAL && qty != 1)) {
                throw DomainException.of(ErrorCode.ORDER_MODIFICATION_INVALID, "orderLineId", line.getId());
            }
            EditionView view = editions.get(line.getEditionId());
            if (qty > line.getQuantity() && (view == null || !view.purchasable())) {
                throw DomainException.of(ErrorCode.ORDER_MODIFICATION_INVALID, "orderLineId", line.getId());
            }
            line.setQuantity(qty);
        }
    }

    private void changeAddress(CustomerOrder order, UUID addressId) {
        OrderAddress shippingRow = order.getAddresses().stream()
                .filter(a -> a.getAddressType() == OrderAddressType.SHIPPING).findFirst()
                .orElseThrow(() -> new DomainException(ErrorCode.ORDER_MODIFICATION_INVALID,
                        "The order has nothing to ship"));
        AddressView a = addresses.find(order.getMemberId(), addressId)
                .orElseThrow(() -> new DomainException(ErrorCode.CHECKOUT_ADDRESS_NOT_FOUND));
        int grams = 0;
        Map<UUID, EditionView> editions = catalog.editions(
                order.getLines().stream().map(OrderLine::getEditionId).toList(), order.getCurrencyId());
        for (OrderLine l : order.getLines()) {
            EditionView e = editions.get(l.getEditionId());
            if (l.getFulfilmentType() == FulfilmentType.PHYSICAL && e != null && e.weightGrams() != null) {
                grams += e.weightGrams() * l.getQuantity();
            }
        }
        List<ShippingOptionView> options = shipping.quote(order.getStoreId(), a.postalAreaId(), Math.max(grams, 1),
                order.getCurrencyId());
        if (options.stream().noneMatch(o -> o.methodId().equals(order.getShippingMethodId()))) {
            throw new DomainException(ErrorCode.ORDER_MODIFICATION_INVALID,
                    "The shipping method is not available for that address");
        }
        shippingRow.setRecipientName(a.recipientName());
        shippingRow.setPhone(a.phone());
        shippingRow.setLine1(a.line1());
        shippingRow.setLine2(a.line2());
        shippingRow.setCity(a.city());
        shippingRow.setStateName(a.state());
        shippingRow.setPincode(a.pincode());
        shippingRow.setCountryIso2(a.countryIso2());
    }

    // ------------------------------------------------------------------ OR4

    public OrderResponse cancel(CallerPrincipal caller, UUID orderId, CancelOrderRequest request, Long expectedVersion) {
        CustomerOrder order = lock(caller, orderId);
        Versions.check(order, expectedVersion);
        if (!CANCELLABLE.contains(order.getStatus())) {
            throw new DomainException(ErrorCode.ORDER_NOT_CANCELLABLE);
        }
        String reason = request == null || request.reason() == null || request.reason().isBlank()
                ? "Cancelled by " + (isSupport(caller) ? "support" : "customer") : request.reason().strip();
        order.setCancelReason(reason);
        lifecycle.move(order, OrderStatus.CANCELLED, reason);
        events.publish(new OrderCancelled(order.getId(), order.getMemberId(), reason));
        log.info("Order {} cancelled by {}", orderId, caller.logId());
        return assembler.order(order);
    }

    // ------------------------------------------------------------------ internals

    private boolean noLivePayment(UUID orderId) {
        return payments.paymentsOfOrder(orderId).stream()
                .allMatch(p -> p.status() == com.bookworm.api.model.PaymentStatus.FAILED
                        || p.status() == com.bookworm.api.model.PaymentStatus.CANCELLED);
    }

    private CustomerOrder visible(CallerPrincipal caller, UUID orderId) {
        CustomerOrder o = orders.findById(orderId).orElseThrow(() -> DomainException.notFound("Order"));
        return check(caller, o);
    }

    private CustomerOrder lock(CallerPrincipal caller, UUID orderId) {
        CustomerOrder o = orders.lockById(orderId).orElseThrow(() -> DomainException.notFound("Order"));
        return check(caller, o);
    }

    private CustomerOrder check(CallerPrincipal caller, CustomerOrder o) {
        if (isSupport(caller) || (caller.isMember() && o.getMemberId().equals(caller.memberId()))) {
            return o;
        }
        throw DomainException.notFound("Order");
    }

    static boolean isSupport(CallerPrincipal caller) {
        return caller.isSystem() || caller.hasRole("SUPPORT");
    }

    private static int clamp(int size) {
        return Math.min(Math.max(size, 1), 100);
    }
}
