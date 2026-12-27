package com.bookworm.ordering.application.service;

import com.bookworm.api.mapping.CommonMappings;
import com.bookworm.api.mapping.CurrencyCodes;
import com.bookworm.api.model.BookMini;
import com.bookworm.api.model.Money;
import com.bookworm.api.model.OrderAddressResponse;
import com.bookworm.api.model.OrderDiscountResponse;
import com.bookworm.api.model.OrderLineResponse;
import com.bookworm.api.model.OrderPaymentRef;
import com.bookworm.api.model.OrderResponse;
import com.bookworm.api.model.OrderResponse.AllowedAction;
import com.bookworm.api.model.OrderSummaryResponse;
import com.bookworm.api.model.OrderTimelineEvent;
import com.bookworm.api.model.OrderTimelineEvent.ActorType;
import com.bookworm.api.model.OrderTimelineResponse;
import com.bookworm.api.model.PageOfOrderSummaryResponse;
import com.bookworm.api.model.PricingBreakdown;
import com.bookworm.api.model.ReturnLineResponse;
import com.bookworm.api.model.ReturnReasonResponse;
import com.bookworm.api.model.ReturnResponse;
import com.bookworm.common.security.CallerPrincipal;
import com.bookworm.contracts.port.CatalogQueryPort;
import com.bookworm.contracts.port.FulfilmentPorts.PaymentViewPort;
import com.bookworm.contracts.port.FulfilmentPorts.ShipmentViewPort;
import com.bookworm.contracts.port.FulfilmentPorts.ShippingQuotePort;
import com.bookworm.contracts.port.PromotionPorts.CouponPort;
import com.bookworm.contracts.port.StorePolicyPort;
import com.bookworm.contracts.port.StorePolicyPort.PolicyView;
import com.bookworm.ordering.domain.model.CustomerOrder;
import com.bookworm.ordering.domain.model.FulfilmentType;
import com.bookworm.ordering.domain.model.OrderAddress;
import com.bookworm.ordering.domain.model.OrderAddressType;
import com.bookworm.ordering.domain.model.OrderDiscount;
import com.bookworm.ordering.domain.model.OrderDiscountType;
import com.bookworm.ordering.domain.model.OrderLine;
import com.bookworm.ordering.domain.model.OrderStatus;
import com.bookworm.ordering.domain.model.OrderStatusHistory;
import com.bookworm.ordering.domain.model.ReturnLine;
import com.bookworm.ordering.domain.model.ReturnRequest;
import com.bookworm.ordering.domain.repository.OrderStatusHistoryRepository;
import com.bookworm.ordering.domain.service.PricingCalculator;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;

/** Builds the order and return responses, including the parts owned by other modules (payments, shipments). */
@Component
@RequiredArgsConstructor
public class OrderAssembler {

    private static final Set<OrderStatus> PAYABLE = EnumSet.of(OrderStatus.CREATED, OrderStatus.PAYMENT_PENDING,
            OrderStatus.PAYMENT_FAILED);
    private static final Set<OrderStatus> CANCELLABLE = EnumSet.of(OrderStatus.CREATED, OrderStatus.PAYMENT_PENDING,
            OrderStatus.PAYMENT_FAILED, OrderStatus.CONFIRMED);

    private final CurrencyCodes currencies;
    private final CatalogQueryPort catalog;
    private final PaymentViewPort payments;
    private final ShipmentViewPort shipments;
    private final ShippingQuotePort shippingQuote;
    private final CouponPort coupons;
    private final StorePolicyPort storePolicy;
    private final OrderStatusHistoryRepository history;
    private final PricingCalculator pricing;

    // ------------------------------------------------------------------ orders

    public OrderResponse order(CustomerOrder o) {
        UUID cur = o.getCurrencyId();
        List<OrderPaymentRef> paymentRefs = payments.paymentsOfOrder(o.getId());
        List<OrderLineResponse> lines = o.getLines().stream().sorted(Comparator.comparingInt(OrderLine::getLineNumber))
                .map(l -> new OrderLineResponse(l.getId(), (int) l.getLineNumber(), l.getEditionId(), l.getBookId(),
                        l.getTitleSnapshot(), l.getIsbn13Snapshot(),
                        com.bookworm.api.model.FulfilmentType.valueOf(l.getFulfilmentType().name()), l.getQuantity(),
                        money(l.getUnitPriceAmount(), cur), money(l.getTaxAmount(), cur),
                        money(pricing.lineTotal(l.getQuantity(), l.getUnitPriceAmount()).add(l.getTaxAmount()), cur)))
                .toList();
        OrderAddressResponse ship = o.getAddresses().stream()
                .filter(a -> a.getAddressType() == OrderAddressType.SHIPPING).findFirst().map(this::address).orElse(null);
        String method = o.getShippingMethodId() == null ? null : shippingQuote.methodCode(o.getShippingMethodId());
        List<OrderDiscountResponse> discounts = o.getDiscounts().stream().map(d -> discount(d, cur)).toList();
        boolean settled = payments.hasSettledPayment(o.getId());
        boolean unpaid = paymentRefs.stream().allMatch(p -> p.status() == com.bookworm.api.model.PaymentStatus.FAILED
                || p.status() == com.bookworm.api.model.PaymentStatus.CANCELLED);
        return new OrderResponse(o.getId(), o.getOrderNumber(), apiStatus(o.getStatus()), o.getCreatedAt(), lines, ship,
                method, pricingOf(o), discounts, paymentRefs, shipments.shipmentsOfOrder(o.getId()),
                o.getCancelReason(), allowedActions(o, settled, unpaid), version(o), o.getCreatedAt());
    }

    public PageOfOrderSummaryResponse summaries(Page<CustomerOrder> page) {
        Set<UUID> bookIds = page.getContent().stream().flatMap(o -> firstLines(o).stream()).map(OrderLine::getBookId)
                .collect(Collectors.toSet());
        Map<UUID, BookMini> minis = bookIds.isEmpty() ? Map.of() : catalog.bookMinis(bookIds);
        List<OrderSummaryResponse> content = page.getContent().stream().map(o -> {
            List<OrderSummaryResponse.FirstItem> first = firstLines(o).stream().map(l -> {
                BookMini m = minis.get(l.getBookId());
                return new OrderSummaryResponse.FirstItem(l.getTitleSnapshot(), m == null ? null : m.coverImageUrl());
            }).toList();
            return new OrderSummaryResponse(o.getId(), o.getOrderNumber(), apiStatus(o.getStatus()), o.getCreatedAt(),
                    money(total(o), o.getCurrencyId()), o.getLines().size(), first,
                    o.getLines().stream().anyMatch(l -> l.getFulfilmentType() == FulfilmentType.DIGITAL), version(o));
        }).toList();
        return new PageOfOrderSummaryResponse(page.getNumber(), page.getSize(), page.getTotalElements(),
                page.getTotalPages(), content);
    }

    public OrderTimelineResponse timeline(CustomerOrder o) {
        List<OrderStatusHistory> rows = history.findByCustomerOrderId(o.getId(), Pageable.unpaged()).getContent().stream()
                .sorted(Comparator.comparing(OrderStatusHistory::getCreatedAt)).toList();
        return new OrderTimelineResponse(rows.stream().map(h -> new OrderTimelineEvent(
                h.getFromStatus() == null ? null : com.bookworm.api.model.OrderStatus.valueOf(h.getFromStatus()),
                com.bookworm.api.model.OrderStatus.valueOf(h.getToStatus()), h.getReason(), h.getCreatedAt(),
                actor(h.getCreatedBy(), o))).toList());
    }

    /** When the order last became DELIVERED, or null. */
    public Instant deliveredAt(CustomerOrder o) {
        return history.findByCustomerOrderId(o.getId(), Pageable.unpaged()).getContent().stream()
                .filter(h -> OrderStatus.DELIVERED.name().equals(h.getToStatus()))
                .map(OrderStatusHistory::getCreatedAt).max(Comparator.naturalOrder()).orElse(null);
    }

    public BigDecimal total(CustomerOrder o) {
        BigDecimal subtotal = o.getLines().stream().map(l -> pricing.lineTotal(l.getQuantity(), l.getUnitPriceAmount()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal tax = o.getLines().stream().map(OrderLine::getTaxAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal disc = o.getDiscounts().stream().map(OrderDiscount::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        return subtotal.add(tax).add(o.getShippingAmount()).subtract(disc);
    }

    public PricingBreakdown pricingOf(CustomerOrder o) {
        UUID cur = o.getCurrencyId();
        BigDecimal subtotal = o.getLines().stream().map(l -> pricing.lineTotal(l.getQuantity(), l.getUnitPriceAmount()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal tax = o.getLines().stream().map(OrderLine::getTaxAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new PricingBreakdown(money(subtotal, cur), money(tax, cur), money(o.getShippingAmount(), cur),
                money(discountSum(o, OrderDiscountType.COUPON), cur),
                money(discountSum(o, OrderDiscountType.GIFT_POINTS), cur), money(total(o), cur));
    }

    // ------------------------------------------------------------------ returns

    public ReturnResponse returnResponse(ReturnRequest r) {
        return returnResponses(List.of(r)).get(0);
    }

    public List<ReturnResponse> returnResponses(Collection<ReturnRequest> requests) {
        Map<UUID, String> refunds = requests.isEmpty() ? Map.of()
                : payments.refundStatusOfReturns(requests.stream().map(ReturnRequest::getId).toList());
        return requests.stream().map(r -> {
            String rs = refunds.get(r.getId());
            List<ReturnLineResponse> lines = r.getLines().stream()
                    .map((ReturnLine l) -> new ReturnLineResponse(l.getOrderLine().getId(),
                            l.getOrderLine().getTitleSnapshot(), l.getQuantity())).toList();
            return new ReturnResponse(r.getId(), r.getRequestNumber(), r.getCustomerOrder().getId(),
                    com.bookworm.api.model.ReturnStatus.valueOf(r.getStatus().name()),
                    new ReturnReasonResponse(r.getReason().getCode(), r.getReason().getDescription()), r.getComment(),
                    lines, rs == null ? null : com.bookworm.api.model.RefundStatus.valueOf(rs), r.getCreatedAt(),
                    version(r));
        }).toList();
    }

    // ------------------------------------------------------------------ helpers

    public static com.bookworm.api.model.OrderStatus apiStatus(OrderStatus s) {
        return com.bookworm.api.model.OrderStatus.valueOf(s.name());
    }

    private Set<AllowedAction> allowedActions(CustomerOrder o, boolean settledPayment, boolean noLivePayment) {
        Set<AllowedAction> a = EnumSet.noneOf(AllowedAction.class);
        OrderStatus s = o.getStatus();
        if (PAYABLE.contains(s)) {
            a.add(AllowedAction.PAY);
            if (!settledPayment && noLivePayment) {
                a.add(AllowedAction.MODIFY);
            }
        }
        if (CANCELLABLE.contains(s)) {
            a.add(AllowedAction.CANCEL);
        }
        if (s == OrderStatus.DELIVERED && returnPossible(o)) {
            a.add(AllowedAction.RETURN);
        }
        if (s == OrderStatus.DELIVERED || s == OrderStatus.COMPLETED) {
            a.add(AllowedAction.REVIEW);
        }
        return a;
    }

    private boolean returnPossible(CustomerOrder o) {
        if (o.getLines().stream().noneMatch(l -> l.getFulfilmentType() == FulfilmentType.PHYSICAL)) {
            return false;
        }
        PolicyView p = storePolicy.forStore(o.getStoreId());
        if (!p.returnAllowed()) {
            return false;
        }
        Instant at = deliveredAt(o);
        return p.returnWindowDays() == null || at == null
                || Instant.now().isBefore(at.plus(Duration.ofDays(p.returnWindowDays())));
    }

    private List<OrderLine> firstLines(CustomerOrder o) {
        return o.getLines().stream().sorted(Comparator.comparingInt(OrderLine::getLineNumber)).limit(3).toList();
    }

    private BigDecimal discountSum(CustomerOrder o, OrderDiscountType type) {
        return o.getDiscounts().stream().filter(d -> d.getDiscountType() == type).map(OrderDiscount::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private OrderDiscountResponse discount(OrderDiscount d, UUID cur) {
        boolean coupon = d.getDiscountType() == OrderDiscountType.COUPON;
        return new OrderDiscountResponse(coupon ? OrderDiscountResponse.Type.COUPON : OrderDiscountResponse.Type.GIFT_POINTS,
                coupon && d.getCouponRedemptionId() != null ? coupons.codeOfRedemption(d.getCouponRedemptionId()) : null,
                coupon ? null : d.getPointsRedeemed(), money(d.getAmount(), cur));
    }

    private OrderAddressResponse address(OrderAddress a) {
        return new OrderAddressResponse(OrderAddressResponse.Type.valueOf(a.getAddressType().name()),
                a.getRecipientName(), a.getPhone(), a.getLine1(), a.getLine2(), a.getCity(), a.getStateName(),
                a.getPincode(), a.getCountryIso2());
    }

    private ActorType actor(UUID createdBy, CustomerOrder o) {
        if (createdBy == null || CallerPrincipal.SYSTEM_ID.equals(createdBy)) {
            return ActorType.SYSTEM;
        }
        return createdBy.equals(o.getMemberId()) ? ActorType.MEMBER : ActorType.SUPPORT;
    }

    private Money money(BigDecimal amount, UUID currencyId) {
        return CommonMappings.money(amount, currencyId, currencies);
    }

    private static Integer version(com.bookworm.common.persistence.AuditedEntity e) {
        return e.getVersion() == null ? null : e.getVersion().intValue();
    }
}
