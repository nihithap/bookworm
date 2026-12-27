package com.bookworm.ordering.application.service;

import com.bookworm.api.mapping.CommonMappings;
import com.bookworm.api.mapping.CurrencyCodes;
import com.bookworm.api.model.AddressResponse;
import com.bookworm.api.model.ApplyCouponRequest;
import com.bookworm.api.model.BookMini;
import com.bookworm.api.model.CheckoutItemResponse;
import com.bookworm.api.model.CheckoutSessionResponse;
import com.bookworm.api.model.DeliveryEstimate;
import com.bookworm.api.model.Money;
import com.bookworm.api.model.OrderResponse;
import com.bookworm.api.model.PlaceOrderRequest;
import com.bookworm.api.model.PricingBreakdown;
import com.bookworm.api.model.RedeemGiftPointsRequest;
import com.bookworm.api.model.SelectShippingMethodRequest;
import com.bookworm.api.model.SetShippingAddressRequest;
import com.bookworm.api.model.ShippingOption;
import com.bookworm.common.error.DomainException;
import com.bookworm.common.error.ErrorCode;
import com.bookworm.common.event.DomainEventPublisher;
import com.bookworm.common.security.CallerPrincipal;
import com.bookworm.contracts.event.Events.OrderPlaced;
import com.bookworm.contracts.port.CartPorts.CartCheckoutPort;
import com.bookworm.contracts.port.CartPorts.CartLineSnapshot;
import com.bookworm.contracts.port.CartPorts.CartSnapshot;
import com.bookworm.contracts.port.CatalogQueryPort;
import com.bookworm.contracts.port.CatalogQueryPort.EditionView;
import com.bookworm.contracts.port.FulfilmentPorts.ShippingOptionView;
import com.bookworm.contracts.port.FulfilmentPorts.ShippingQuotePort;
import com.bookworm.contracts.port.IdentityPorts.AddressView;
import com.bookworm.contracts.port.IdentityPorts.MemberAddressPort;
import com.bookworm.contracts.port.PromotionPorts.CouponLine;
import com.bookworm.contracts.port.PromotionPorts.CouponPort;
import com.bookworm.contracts.port.PromotionPorts.CouponQuote;
import com.bookworm.contracts.port.PromotionPorts.GiftPointsPort;
import com.bookworm.contracts.port.StorePolicyPort;
import com.bookworm.contracts.port.StorePolicyPort.PolicyView;
import com.bookworm.ordering.domain.model.CheckoutLine;
import com.bookworm.ordering.domain.model.CheckoutSession;
import com.bookworm.ordering.domain.model.CheckoutStatus;
import com.bookworm.ordering.domain.model.CustomerOrder;
import com.bookworm.ordering.domain.model.FulfilmentType;
import com.bookworm.ordering.domain.model.OrderAddress;
import com.bookworm.ordering.domain.model.OrderAddressType;
import com.bookworm.ordering.domain.model.OrderDiscount;
import com.bookworm.ordering.domain.model.OrderDiscountType;
import com.bookworm.ordering.domain.model.OrderLine;
import com.bookworm.ordering.domain.repository.CheckoutSessionRepository;
import com.bookworm.ordering.domain.repository.CustomerOrderRepository;
import com.bookworm.ordering.domain.service.NumberGenerator;
import com.bookworm.ordering.domain.service.PricingCalculator;
import com.bookworm.ordering.domain.service.PricingCalculator.Pricing;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Checkout (CK1 to CK10): turns the member's cart into an order.
 *
 * <p>Life cycle: a session locks the cart (CHECKING_OUT) and snapshots its lines. For physical carts the member
 * picks an address (ADDRESS_SET) and a shipping method; the session is then READY_TO_PLACE (the
 * SHIPPING_SELECTED status is never a resting state). Digital-only sessions are READY_TO_PLACE from the start.
 * A session lives {@value #TTL_MINUTES} minutes. Placing the order re-checks stock, prices, coupon and points,
 * creates the order, reserves the coupon and the points, marks the cart converted and publishes
 * {@code OrderPlaced}. Placing a session that is already PLACED returns the same order (idempotent).
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class CheckoutService {

    public static final int TTL_MINUTES = 30;
    private static final Set<CheckoutStatus> OPEN = EnumSet.of(CheckoutStatus.STARTED, CheckoutStatus.ADDRESS_SET,
            CheckoutStatus.SHIPPING_SELECTED, CheckoutStatus.READY_TO_PLACE);

    private final CheckoutSessionRepository sessions;
    private final CustomerOrderRepository orders;
    private final CartCheckoutPort carts;
    private final MemberAddressPort addresses;
    private final ShippingQuotePort shipping;
    private final StorePolicyPort storePolicy;
    private final CouponPort coupons;
    private final GiftPointsPort points;
    private final CatalogQueryPort catalog;
    private final CurrencyCodes currencies;
    private final PricingCalculator calculator;
    private final OrderLifecycle lifecycle;
    private final OrderAssembler assembler;
    private final DomainEventPublisher events;

    // ------------------------------------------------------------------ CK1, CK2

    /** Starts checkout for the member's cart, or returns the session that is already open for it. */
    public CheckoutSessionResponse create(CallerPrincipal caller) {
        UUID memberId = caller.requireMember();
        CartSnapshot cart = carts.lockForCheckout(memberId);
        for (CheckoutSession existing : sessions.findByCartId(cart.cartId())) {
            if (!OPEN.contains(existing.getStatus())) {
                continue;
            }
            if (existing.getExpiresAt().isBefore(Instant.now())) {
                expire(existing);
                continue;
            }
            return view(existing);
        }
        List<UUID> editionIds = cart.lines().stream().map(CartLineSnapshot::editionId).toList();
        Map<UUID, EditionView> editions = catalog.editions(editionIds, cart.currencyId());
        verifyLines(cart.lines().stream().map(l -> new LineCheck(l.editionId(), l.unitPriceAmount())).toList(), editions);

        CheckoutSession s = new CheckoutSession();
        s.setCartId(cart.cartId());
        s.setMemberId(memberId);
        s.setStoreId(cart.storeId());
        s.setCurrencyId(cart.currencyId());
        s.setExpiresAt(Instant.now().plus(Duration.ofMinutes(TTL_MINUTES)));
        for (CartLineSnapshot l : cart.lines()) {
            CheckoutLine line = new CheckoutLine();
            line.setEditionId(l.editionId());
            line.setQuantity(l.quantity());
            line.setUnitPriceAmount(l.unitPriceAmount());
            s.addCheckoutLine(line);
        }
        boolean physical = cart.lines().stream().anyMatch(l -> !isDigital(editions.get(l.editionId())));
        s.setStatus(physical ? CheckoutStatus.STARTED : CheckoutStatus.READY_TO_PLACE);
        sessions.saveAndFlush(s);
        log.info("Checkout {} started for cart {} by member {}", s.getId(), cart.cartId(), memberId);
        return view(s);
    }

    public CheckoutSessionResponse get(CallerPrincipal caller, UUID sessionId) {
        CheckoutSession s = owned(caller, sessionId);
        if (OPEN.contains(s.getStatus()) && s.getExpiresAt().isBefore(Instant.now())) {
            expire(s);
        }
        return view(s);
    }

    // ------------------------------------------------------------------ CK3, CK4

    public CheckoutSessionResponse setShippingAddress(CallerPrincipal caller, UUID sessionId, SetShippingAddressRequest request) {
        CheckoutSession s = openOwned(caller, sessionId);
        Basket before = basket(s, true);
        if (!before.physical()) {
            throw new DomainException(ErrorCode.CHECKOUT_SHIPPING_NOT_REQUIRED);
        }
        AddressView a = addresses.find(s.getMemberId(), request.addressId())
                .orElseThrow(() -> new DomainException(ErrorCode.CHECKOUT_ADDRESS_NOT_FOUND));
        if (quote(s, before.policy(), a, before.lines(), before.editions()).isEmpty()) {
            throw new DomainException(ErrorCode.CHECKOUT_NOT_SERVICEABLE);
        }
        s.setShippingAddressId(a.id());
        s.setShippingMethodId(null);
        s.setShippingAmount(null);
        s.setStatus(CheckoutStatus.ADDRESS_SET);
        sessions.saveAndFlush(s);
        log.info("Checkout {}: address set", s.getId());
        return view(s);
    }

    public CheckoutSessionResponse selectShippingMethod(CallerPrincipal caller, UUID sessionId,
                                                        SelectShippingMethodRequest request) {
        CheckoutSession s = openOwned(caller, sessionId);
        Basket b = basket(s, true);
        if (!b.physical()) {
            throw new DomainException(ErrorCode.CHECKOUT_SHIPPING_NOT_REQUIRED);
        }
        if (b.address() == null) {
            throw new DomainException(ErrorCode.CHECKOUT_ADDRESS_REQUIRED);
        }
        ShippingOptionView option = b.options().stream()
                .filter(o -> o.methodCode().equalsIgnoreCase(request.shippingMethodCode())).findFirst()
                .orElseThrow(() -> new DomainException(ErrorCode.CHECKOUT_SHIPPING_METHOD_UNAVAILABLE));
        s.setShippingMethodId(option.methodId());
        s.setShippingAmount(option.amount());
        s.setStatus(CheckoutStatus.READY_TO_PLACE);
        sessions.saveAndFlush(s);
        log.info("Checkout {}: shipping method {} selected", s.getId(), option.methodCode());
        return view(s);
    }

    // ------------------------------------------------------------------ CK5 - CK8

    public CheckoutSessionResponse applyCoupon(CallerPrincipal caller, UUID sessionId, ApplyCouponRequest request) {
        CheckoutSession s = openOwned(caller, sessionId);
        Basket b = basket(s, true);
        if (s.getCouponId() != null) {
            throw new DomainException(ErrorCode.COUPON_ALREADY_APPLIED);
        }
        CouponQuote q = coupons.validate(request.code(), s.getMemberId(), s.getStoreId(), s.getCurrencyId(),
                couponLines(s, b));
        s.setCouponId(q.couponId());
        sessions.saveAndFlush(s);
        log.info("Checkout {}: coupon {} applied", s.getId(), q.couponId());
        return view(s);
    }

    public CheckoutSessionResponse removeCoupon(CallerPrincipal caller, UUID sessionId) {
        CheckoutSession s = openOwned(caller, sessionId);
        s.setCouponId(null);
        sessions.saveAndFlush(s);
        return view(s);
    }

    public CheckoutSessionResponse redeemGiftPoints(CallerPrincipal caller, UUID sessionId, RedeemGiftPointsRequest request) {
        CheckoutSession s = openOwned(caller, sessionId);
        int requested = request.points() == null ? 0 : request.points();
        s.setGiftPointsToRedeem(0);
        Basket b = basket(s, true);
        checkPoints(s.getMemberId(), requested, b);
        s.setGiftPointsToRedeem(requested);
        sessions.saveAndFlush(s);
        log.info("Checkout {}: {} gift points to redeem", s.getId(), requested);
        return view(s);
    }

    public CheckoutSessionResponse removeGiftPoints(CallerPrincipal caller, UUID sessionId) {
        CheckoutSession s = openOwned(caller, sessionId);
        s.setGiftPointsToRedeem(0);
        sessions.saveAndFlush(s);
        return view(s);
    }

    // ------------------------------------------------------------------ CK9

    public OrderResponse placeOrder(CallerPrincipal caller, UUID sessionId, PlaceOrderRequest request) {
        UUID memberId = caller.requireMember();
        CheckoutSession s = sessions.lockById(sessionId).filter(x -> x.getMemberId().equals(memberId))
                .orElseThrow(() -> DomainException.notFound("Checkout session"));
        if (s.getStatus() == CheckoutStatus.PLACED) {
            log.info("Checkout {} already placed; returning its order", s.getId());
            return assembler.order(orders.findByCheckoutSessionId(s.getId()).orElseThrow());
        }
        ensureOpen(s);
        if (!Boolean.TRUE.equals(request.acceptTerms())) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "acceptTerms must be true");
        }
        Basket b = basket(s, false);
        if (b.physical() && (b.address() == null || s.getShippingMethodId() == null)) {
            throw new DomainException(ErrorCode.CHECKOUT_INCOMPLETE);
        }
        verifyLines(b.lines().stream().map(l -> new LineCheck(l.getEditionId(), l.getUnitPriceAmount())).toList(),
                b.editions());
        int pts = s.getGiftPointsToRedeem();
        if (pts > 0) {
            checkPoints(memberId, pts, b);
        }

        CustomerOrder order = new CustomerOrder();
        String number;
        do {
            number = NumberGenerator.next("BW");
        } while (orders.existsByOrderNumber(number));
        order.setOrderNumber(number);
        order.setMemberId(memberId);
        order.setStoreId(s.getStoreId());
        order.setCheckoutSession(s);
        order.setCurrencyId(s.getCurrencyId());
        order.setShippingMethodId(b.physical() ? s.getShippingMethodId() : null);
        order.setShippingAmount(b.pricing().shipping());
        int n = 1;
        for (CheckoutLine l : b.lines()) {
            EditionView e = b.editions().get(l.getEditionId());
            OrderLine ol = new OrderLine();
            ol.setLineNumber((short) n++);
            ol.setEditionId(l.getEditionId());
            ol.setBookId(e.bookId());
            ol.setTitleSnapshot(e.bookTitle());
            ol.setIsbn13Snapshot(e.isbn13());
            ol.setFulfilmentType(e.digital() ? FulfilmentType.DIGITAL : FulfilmentType.PHYSICAL);
            ol.setQuantity(l.getQuantity());
            ol.setUnitPriceAmount(l.getUnitPriceAmount());
            ol.setTaxAmount(BigDecimal.ZERO);
            order.addOrderLine(ol);
        }
        if (b.physical()) {
            AddressView a = b.address();
            OrderAddress oa = new OrderAddress();
            oa.setAddressType(OrderAddressType.SHIPPING);
            oa.setRecipientName(a.recipientName());
            oa.setPhone(a.phone());
            oa.setLine1(a.line1());
            oa.setLine2(a.line2());
            oa.setCity(a.city());
            oa.setStateName(a.state());
            oa.setPincode(a.pincode());
            oa.setCountryIso2(a.countryIso2());
            order.addOrderAddress(oa);
        }
        orders.saveAndFlush(order);

        if (b.coupon() != null) {
            UUID redemptionId = coupons.reserve(b.coupon().couponId(), memberId, order.getId(), b.coupon().discount());
            if (b.coupon().discount().signum() > 0) {
                OrderDiscount d = new OrderDiscount();
                d.setDiscountType(OrderDiscountType.COUPON);
                d.setCouponRedemptionId(redemptionId);
                d.setAmount(b.coupon().discount());
                order.addOrderDiscount(d);
            }
        }
        if (pts > 0) {
            points.reserve(memberId, order.getId(), pts);
            OrderDiscount d = new OrderDiscount();
            d.setDiscountType(OrderDiscountType.GIFT_POINTS);
            d.setPointsRedeemed(pts);
            d.setAmount(b.pricing().pointsDiscount());
            order.addOrderDiscount(d);
        }
        orders.saveAndFlush(order);
        lifecycle.recordCreated(order, request.notes() == null ? "Order placed" : "Order placed: " + request.notes());

        s.setStatus(CheckoutStatus.PLACED);
        sessions.saveAndFlush(s);
        carts.markConverted(s.getCartId());
        events.publish(new OrderPlaced(order.getId(), memberId));
        log.info("Order {} placed from checkout {} by member {}", order.getId(), s.getId(), memberId);
        return assembler.order(order);
    }

    // ------------------------------------------------------------------ CK10

    public void cancel(CallerPrincipal caller, UUID sessionId) {
        CheckoutSession s = owned(caller, sessionId);
        if (s.getStatus() == CheckoutStatus.PLACED) {
            throw new DomainException(ErrorCode.CHECKOUT_INVALID_STATE);
        }
        carts.unlock(s.getCartId());
        sessions.delete(s);
        log.info("Checkout {} cancelled by {}", s.getId(), caller.logId());
    }

    // ------------------------------------------------------------------ internals

    private record LineCheck(UUID editionId, BigDecimal unitPrice) {
    }

    /** Everything a response or a placement needs, derived from the session and live data. */
    private record Basket(PolicyView policy, List<CheckoutLine> lines, Map<UUID, EditionView> editions,
                          boolean physical, BigDecimal subtotal, AddressView address,
                          List<ShippingOptionView> options, CouponQuote coupon, Pricing pricing) {
    }

    /**
     * @param lenient true for reads and edits: a coupon or shipping method that is no longer valid is dropped from
     *                the session. false when placing the order: the same situations are errors.
     */
    private Basket basket(CheckoutSession s, boolean lenient) {
        PolicyView policy = storePolicy.forStore(s.getStoreId());
        List<CheckoutLine> lines = s.getLines().stream().sorted(Comparator.comparing(CheckoutLine::getCreatedAt,
                Comparator.nullsLast(Comparator.naturalOrder())).thenComparing(CheckoutLine::getId)).toList();
        Map<UUID, EditionView> editions = catalog.editions(lines.stream().map(CheckoutLine::getEditionId).toList(),
                s.getCurrencyId());
        boolean physical = lines.stream().anyMatch(l -> !isDigital(editions.get(l.getEditionId())));
        BigDecimal subtotal = lines.stream().map(l -> calculator.lineTotal(l.getQuantity(), l.getUnitPriceAmount()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        AddressView address = null;
        List<ShippingOptionView> options = List.of();
        if (physical && s.getShippingAddressId() != null) {
            address = addresses.find(s.getMemberId(), s.getShippingAddressId()).orElse(null);
            if (address != null) {
                options = quote(s, policy, address, lines, editions);
            }
        }
        boolean changed = false;
        if (s.getShippingMethodId() != null) {
            ShippingOptionView current = options.stream().filter(o -> o.methodId().equals(s.getShippingMethodId()))
                    .findFirst().orElse(null);
            if (current != null) {
                if (s.getShippingAmount() == null || s.getShippingAmount().compareTo(current.amount()) != 0) {
                    s.setShippingAmount(current.amount());
                    changed = true;
                }
            } else if (lenient) {
                s.setShippingMethodId(null);
                s.setShippingAmount(null);
                s.setStatus(address == null ? CheckoutStatus.STARTED : CheckoutStatus.ADDRESS_SET);
                changed = true;
            } else {
                throw new DomainException(ErrorCode.CHECKOUT_SHIPPING_METHOD_UNAVAILABLE);
            }
        }
        Basket draft = new Basket(policy, lines, editions, physical, subtotal, address, options, null, null);
        CouponQuote coupon = null;
        if (s.getCouponId() != null) {
            try {
                coupon = coupons.revalidate(s.getCouponId(), s.getMemberId(), s.getStoreId(), s.getCurrencyId(),
                        couponLines(s, draft));
            } catch (DomainException e) {
                if (!lenient) {
                    throw e;
                }
                log.info("Checkout {}: coupon dropped ({})", s.getId(), e.code());
                s.setCouponId(null);
                changed = true;
            }
        }
        if (changed) {
            sessions.saveAndFlush(s);
        }
        BigDecimal ship = calculator.shipping(physical, s.getShippingAmount(), subtotal, policy.freeShippingThreshold(),
                coupon != null && coupon.freeShipping());
        Pricing pricing = calculator.price(subtotal, ship, coupon == null ? BigDecimal.ZERO : coupon.discount(),
                calculator.pointsDiscount(s.getGiftPointsToRedeem(), policy.giftPointValue()));
        return new Basket(policy, lines, editions, physical, subtotal, address, options, coupon, pricing);
    }

    private List<ShippingOptionView> quote(CheckoutSession s, PolicyView policy, AddressView address,
                                           List<CheckoutLine> lines, Map<UUID, EditionView> editions) {
        int grams = 0;
        for (CheckoutLine l : lines) {
            EditionView e = editions.get(l.getEditionId());
            if (!isDigital(e) && e != null && e.weightGrams() != null) {
                grams += e.weightGrams() * l.getQuantity();
            }
        }
        return shipping.quote(s.getStoreId(), address.postalAreaId(), Math.max(grams, 1), s.getCurrencyId());
    }

    private List<CouponLine> couponLines(CheckoutSession s, Basket b) {
        Set<UUID> bookIds = new HashSet<>();
        b.editions().values().forEach(e -> bookIds.add(e.bookId()));
        Map<UUID, Set<UUID>> categories = catalog.categoryIdsWithAncestors(bookIds);
        List<CouponLine> result = new ArrayList<>();
        for (CheckoutLine l : b.lines()) {
            EditionView e = b.editions().get(l.getEditionId());
            if (e != null) {
                result.add(new CouponLine(e.bookId(), categories.getOrDefault(e.bookId(), Set.of()),
                        calculator.lineTotal(l.getQuantity(), l.getUnitPriceAmount())));
            }
        }
        return result;
    }

    private void checkPoints(UUID memberId, int requested, Basket b) {
        if (requested < 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "points must not be negative");
        }
        if (requested == 0) {
            return;
        }
        if (b.policy().giftPointValue() == null || b.policy().giftPointValue().signum() <= 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "Gift points cannot be redeemed in this store");
        }
        if (points.available(memberId) < requested) {
            throw new DomainException(ErrorCode.GIFT_POINTS_INSUFFICIENT);
        }
        BigDecimal discount = calculator.pointsDiscount(requested, b.policy().giftPointValue());
        BigDecimal payable = b.pricing() == null ? b.subtotal()
                : b.pricing().subtotal().add(b.pricing().shipping()).subtract(b.pricing().couponDiscount());
        if (discount.compareTo(payable) >= 0) {
            throw new DomainException(ErrorCode.GIFT_POINTS_EXCEED_ORDER_TOTAL);
        }
    }

    /** Every line must be purchasable now and priced as in the cart snapshot. */
    private void verifyLines(List<LineCheck> lines, Map<UUID, EditionView> editions) {
        List<UUID> unavailable = new ArrayList<>();
        List<UUID> changed = new ArrayList<>();
        for (LineCheck l : lines) {
            EditionView e = editions.get(l.editionId());
            if (e == null || !e.purchasable()) {
                unavailable.add(l.editionId());
            } else if (e.priceAmount().compareTo(l.unitPrice()) != 0) {
                changed.add(l.editionId());
            }
        }
        if (!unavailable.isEmpty()) {
            throw new DomainException(ErrorCode.CHECKOUT_STOCK_UNAVAILABLE,
                    ErrorCode.CHECKOUT_STOCK_UNAVAILABLE.defaultMessage(), Map.of("editionIds", unavailable));
        }
        if (!changed.isEmpty()) {
            throw new DomainException(ErrorCode.CHECKOUT_PRICE_CHANGED,
                    ErrorCode.CHECKOUT_PRICE_CHANGED.defaultMessage(), Map.of("editionIds", changed));
        }
    }

    private static boolean isDigital(EditionView e) {
        return e != null && e.digital();
    }

    private CheckoutSession owned(CallerPrincipal caller, UUID id) {
        UUID memberId = caller.requireMember();
        return sessions.findById(id).filter(s -> s.getMemberId().equals(memberId))
                .orElseThrow(() -> DomainException.notFound("Checkout session"));
    }

    private CheckoutSession openOwned(CallerPrincipal caller, UUID id) {
        CheckoutSession s = owned(caller, id);
        ensureOpen(s);
        return s;
    }

    private void ensureOpen(CheckoutSession s) {
        if (s.getStatus() == CheckoutStatus.PLACED) {
            throw new DomainException(ErrorCode.CHECKOUT_INVALID_STATE);
        }
        if (s.getStatus() == CheckoutStatus.EXPIRED || s.getExpiresAt().isBefore(Instant.now())) {
            throw new DomainException(ErrorCode.CHECKOUT_EXPIRED);
        }
    }

    private void expire(CheckoutSession s) {
        s.setStatus(CheckoutStatus.EXPIRED);
        sessions.saveAndFlush(s);
        carts.unlock(s.getCartId());
        log.info("Checkout {} expired", s.getId());
    }

    // ------------------------------------------------------------------ response

    private CheckoutSessionResponse view(CheckoutSession s) {
        Basket b = basket(s, true);
        UUID cur = s.getCurrencyId();
        Map<UUID, BookMini> minis = catalog.bookMinis(b.editions().values().stream().map(EditionView::bookId).toList());
        List<CheckoutItemResponse> items = new ArrayList<>();
        for (CheckoutLine l : b.lines()) {
            EditionView e = b.editions().get(l.getEditionId());
            items.add(new CheckoutItemResponse(l.getEditionId(), e == null ? null : minis.get(e.bookId()),
                    l.getQuantity(), money(l.getUnitPriceAmount(), cur),
                    money(calculator.lineTotal(l.getQuantity(), l.getUnitPriceAmount()), cur)));
        }
        AddressView a = b.address();
        AddressResponse addr = a == null ? null : new AddressResponse(a.id(), a.label(), a.recipientName(), a.phone(),
                a.line1(), a.line2(), a.pincode(), a.city(), a.state(), a.countryIso2(), a.isDefault(),
                a.version() == null ? null : a.version().intValue());
        LocalDate today = LocalDate.now();
        List<ShippingOption> options = b.options().stream().map(o -> new ShippingOption(o.methodCode(), o.methodName(),
                money(o.amount(), cur),
                new DeliveryEstimate(today.plusDays(o.slaMinDays()), today.plusDays(o.slaMaxDays()), false))).toList();
        String selected = b.options().stream().filter(o -> o.methodId().equals(s.getShippingMethodId()))
                .map(ShippingOptionView::methodCode).findFirst().orElse(null);
        CheckoutSessionResponse.Coupon coupon = b.coupon() == null ? null
                : new CheckoutSessionResponse.Coupon(b.coupon().code(),
                money(b.coupon().discount(), cur));
        CheckoutSessionResponse.GiftPoints gp = new CheckoutSessionResponse.GiftPoints(s.getGiftPointsToRedeem(),
                points.available(s.getMemberId()), money(b.pricing().pointsDiscount(), cur));
        Pricing p = b.pricing();
        PricingBreakdown pricing = new PricingBreakdown(money(p.subtotal(), cur), money(p.tax(), cur),
                money(p.shipping(), cur), money(p.couponDiscount(), cur), money(p.pointsDiscount(), cur),
                money(p.total(), cur));
        return new CheckoutSessionResponse(s.getId(), CheckoutSessionResponse.Status.valueOf(s.getStatus().name()),
                s.getExpiresAt(), items, b.physical(), addr, options, selected, coupon, gp, pricing,
                s.getVersion() == null ? null : s.getVersion().intValue());
    }

    private Money money(BigDecimal amount, UUID currencyId) {
        return CommonMappings.money(amount, currencyId, currencies);
    }
}
