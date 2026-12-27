package com.bookworm.cart.application.service;

import com.bookworm.api.mapping.CommonMappings;
import com.bookworm.api.mapping.CurrencyCodes;
import com.bookworm.api.model.AddCartItemRequest;
import com.bookworm.api.model.BookMini;
import com.bookworm.api.model.CartItemResponse;
import com.bookworm.api.model.CartResponse;
import com.bookworm.api.model.CartSummaryResponse;
import com.bookworm.api.model.EditionSummary;
import com.bookworm.api.model.MergeCartRequest;
import com.bookworm.api.model.Money;
import com.bookworm.api.model.UpdateCartItemRequest;
import com.bookworm.cart.domain.model.Cart;
import com.bookworm.cart.domain.model.CartItem;
import com.bookworm.cart.domain.model.CartStatus;
import com.bookworm.cart.domain.repository.CartRepository;
import com.bookworm.cart.web.mapper.CartItemMapper;
import com.bookworm.cart.web.mapper.CartMapper;
import com.bookworm.common.error.DomainException;
import com.bookworm.common.error.ErrorCode;
import com.bookworm.common.security.CallerPrincipal;
import com.bookworm.contracts.port.CatalogQueryPort;
import com.bookworm.contracts.port.CatalogQueryPort.EditionView;
import com.bookworm.contracts.port.IdentityPorts.GuestSessionPort;
import com.bookworm.contracts.port.StorePolicyPort;
import com.bookworm.contracts.port.StorePolicyPort.PolicyView;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Shopping cart for members and guests (CR1 to CR8).
 *
 * <p>Rules: one ACTIVE cart per owner and store; at most {@value #MAX_LINES} lines; a line holds at most the store's
 * per-line maximum (an eBook exactly 1); only sellable editions can be added; a cart that is in checkout
 * (CHECKING_OUT, shown as LOCKED) cannot be changed. Each line keeps the unit price from the moment it was added or
 * last refreshed; the response shows the current price next to it so the client can warn about changes.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class CartService {

    public static final int MAX_LINES = 50;

    private final CartRepository carts;
    private final CatalogQueryPort catalog;
    private final StorePolicyPort storePolicy;
    private final GuestSessionPort guestSessions;
    private final CartMapper cartMapper;
    private final CartItemMapper itemMapper;
    private final CurrencyCodes currencyCodes;

    // ------------------------------------------------------------------ CR1, CR2

    /** The caller's cart. An empty ACTIVE cart is created on first use. */
    public CartResponse get(CallerPrincipal caller) {
        return response(openCart(caller, true).orElseThrow());
    }

    @Transactional(readOnly = true)
    public CartSummaryResponse summary(CallerPrincipal caller) {
        return openCart(caller, false).map(c -> new CartSummaryResponse(
                c.getItems().stream().mapToInt(CartItem::getQuantity).sum(), c.getItems().size()))
                .orElse(new CartSummaryResponse(0, 0));
    }

    // ------------------------------------------------------------------ CR3

    public CartResponse addItem(CallerPrincipal caller, AddCartItemRequest request) {
        PolicyView policy = storePolicy.defaultStorePolicy();
        Cart cart = mutableCart(caller, policy);
        add(cart, request.editionId(), request.quantity(), policy);
        carts.saveAndFlush(cart);
        log.info("Cart {}: edition {} x{} added by {}", cart.getId(), request.editionId(), request.quantity(), caller.logId());
        return response(cart);
    }

    /** Used by the wishlist module through {@code CartPort}. */
    public CartResponse addItemForMember(UUID memberId, UUID editionId, int quantity) {
        return addItem(CallerPrincipal.member(memberId, Set.of(), null), new AddCartItemRequest(editionId, quantity));
    }

    // ------------------------------------------------------------------ CR4 - CR6

    public CartResponse clear(CallerPrincipal caller) {
        Cart cart = mutableCart(caller, storePolicy.defaultStorePolicy());
        List.copyOf(cart.getItems()).forEach(cart::removeCartItem);
        touch(cart);
        carts.saveAndFlush(cart);
        log.info("Cart {} cleared by {}", cart.getId(), caller.logId());
        return response(cart);
    }

    public CartResponse updateItem(CallerPrincipal caller, UUID itemId, UpdateCartItemRequest request) {
        PolicyView policy = storePolicy.defaultStorePolicy();
        Cart cart = mutableCart(caller, policy);
        CartItem item = item(cart, itemId);
        EditionView e = catalog.editions(List.of(item.getEditionId()), cart.getCurrencyId()).get(item.getEditionId());
        int qty = request.quantity();
        checkQuantity(e, qty, policy);
        if (qty > item.getQuantity() && (e == null || !e.purchasable())) {
            throw DomainException.of(ErrorCode.CART_EDITION_UNAVAILABLE, "editionId", item.getEditionId());
        }
        item.setQuantity(qty);
        touch(cart);
        carts.saveAndFlush(cart);
        log.info("Cart {}: line {} set to {} by {}", cart.getId(), itemId, qty, caller.logId());
        return response(cart);
    }

    public CartResponse removeItem(CallerPrincipal caller, UUID itemId) {
        Cart cart = mutableCart(caller, storePolicy.defaultStorePolicy());
        cart.removeCartItem(item(cart, itemId));
        touch(cart);
        carts.saveAndFlush(cart);
        log.info("Cart {}: line {} removed by {}", cart.getId(), itemId, caller.logId());
        return response(cart);
    }

    // ------------------------------------------------------------------ CR7

    /** Moves the guest's lines into the member's cart. */
    public CartResponse merge(CallerPrincipal caller, MergeCartRequest request) {
        UUID memberId = caller.requireMember();
        if (!mergeGuestCart(memberId, request.guestSessionId())) {
            throw new DomainException(ErrorCode.CART_MERGE_SOURCE_INVALID);
        }
        return response(openCart(caller, true).orElseThrow());
    }

    /**
     * Merge without throwing for ordinary "nothing to merge" cases, so that a caller in another module can ask
     * without poisoning its own transaction.
     *
     * @return true when at least one line was moved
     */
    public boolean mergeGuestCart(UUID memberId, UUID guestSessionId) {
        if (guestSessionId == null || !guestSessions.isActive(guestSessionId)) {
            return false;
        }
        PolicyView policy = storePolicy.defaultStorePolicy();
        Optional<Cart> source = carts.findFirstByGuestSessionIdAndStatusOrderByLastActivityAtDesc(guestSessionId, CartStatus.ACTIVE);
        if (source.isEmpty() || source.get().getItems().isEmpty()) {
            return false;
        }
        Optional<Cart> existing = findMemberCart(memberId, policy.storeId());
        if (existing.isPresent() && existing.get().getStatus() != CartStatus.ACTIVE) {
            log.warn("Guest cart not merged: cart of member {} is in checkout", memberId);
            return false;
        }
        Cart target = existing.orElseGet(() -> newCart(memberId, null, policy));
        Cart guest = source.get();

        Map<UUID, EditionView> views = catalog.editions(
                guest.getItems().stream().map(CartItem::getEditionId).toList(), target.getCurrencyId());
        int moved = 0;
        int dropped = 0;
        for (CartItem gi : List.copyOf(guest.getItems())) {
            EditionView v = views.get(gi.getEditionId());
            if (v == null || !v.purchasable()) {
                dropped++;
                continue;
            }
            CartItem same = byEdition(target, gi.getEditionId());
            if (same != null) {
                same.setQuantity(clamp(v, same.getQuantity() + gi.getQuantity(), policy));
                same.setUnitPriceAmount(v.priceAmount());
                moved++;
            } else if (target.getItems().size() < MAX_LINES) {
                target.addCartItem(newItem(v, clamp(v, gi.getQuantity(), policy)));
                moved++;
            } else {
                dropped++;
            }
        }
        touch(target);
        carts.saveAndFlush(target);
        guest.setStatus(CartStatus.MERGED);
        guest.setMergedIntoCart(target);
        carts.saveAndFlush(guest);
        guestSessions.markConverted(guestSessionId, memberId);
        log.info("Guest cart {} merged into cart {} of member {} ({} lines moved, {} dropped)",
                guest.getId(), target.getId(), memberId, moved, dropped);
        return moved > 0;
    }

    // ------------------------------------------------------------------ CR8

    /** Sets every line to its current price. Lines whose edition is no longer priced keep their old price. */
    public CartResponse refreshPrices(CallerPrincipal caller) {
        Cart cart = mutableCart(caller, storePolicy.defaultStorePolicy());
        Map<UUID, EditionView> views = catalog.editions(
                cart.getItems().stream().map(CartItem::getEditionId).toList(), cart.getCurrencyId());
        int changed = 0;
        for (CartItem i : cart.getItems()) {
            EditionView v = views.get(i.getEditionId());
            if (v != null && v.priceAmount() != null && v.priceAmount().compareTo(i.getUnitPriceAmount()) != 0) {
                i.setUnitPriceAmount(v.priceAmount());
                changed++;
            }
        }
        touch(cart);
        carts.saveAndFlush(cart);
        log.info("Cart {}: {} line prices refreshed by {}", cart.getId(), changed, caller.logId());
        return response(cart);
    }

    // ------------------------------------------------------------------ checkout hooks (CartCheckoutPort)

    /** ACTIVE to CHECKING_OUT. Returns the cart; an empty or missing cart is {@code CHECKOUT_CART_EMPTY}. */
    public Cart lockForCheckout(UUID memberId) {
        PolicyView policy = storePolicy.defaultStorePolicy();
        Cart cart = findMemberCart(memberId, policy.storeId())
                .filter(c -> c.getStatus() == CartStatus.ACTIVE || c.getStatus() == CartStatus.CHECKING_OUT)
                .orElseThrow(() -> new DomainException(ErrorCode.CHECKOUT_CART_EMPTY));
        if (cart.getItems().isEmpty()) {
            throw new DomainException(ErrorCode.CHECKOUT_CART_EMPTY);
        }
        if (cart.getStatus() == CartStatus.ACTIVE) {
            cart.setStatus(CartStatus.CHECKING_OUT);
            touch(cart);
            carts.saveAndFlush(cart);
            log.info("Cart {} locked for checkout", cart.getId());
        }
        return cart;
    }

    public void unlock(UUID cartId) {
        carts.findById(cartId).filter(c -> c.getStatus() == CartStatus.CHECKING_OUT).ifPresent(c -> {
            c.setStatus(CartStatus.ACTIVE);
            touch(c);
            log.info("Cart {} unlocked", cartId);
        });
    }

    public void markConverted(UUID cartId) {
        Cart c = carts.findById(cartId).orElseThrow(() -> DomainException.notFound("Cart"));
        c.setStatus(CartStatus.CONVERTED);
        log.info("Cart {} converted to an order", cartId);
    }

    // ------------------------------------------------------------------ internals

    private void add(Cart cart, UUID editionId, int quantity, PolicyView policy) {
        EditionView e = catalog.editions(List.of(editionId), cart.getCurrencyId()).get(editionId);
        if (e == null) {
            throw DomainException.of(ErrorCode.CART_EDITION_NOT_FOUND, "editionId", editionId);
        }
        if (!e.purchasable()) {
            throw DomainException.of(ErrorCode.CART_EDITION_UNAVAILABLE, "editionId", editionId);
        }
        CartItem line = byEdition(cart, editionId);
        if (e.digital()) {
            if (quantity != 1) {
                throw new DomainException(ErrorCode.CART_DIGITAL_QUANTITY_INVALID);
            }
            if (line != null) { // already in the cart: an eBook is bought once
                line.setUnitPriceAmount(e.priceAmount());
                touch(cart);
                return;
            }
        }
        int total = (line == null ? 0 : line.getQuantity()) + quantity;
        checkQuantity(e, total, policy);
        if (line == null) {
            if (cart.getItems().size() >= MAX_LINES) {
                throw new DomainException(ErrorCode.CART_LINE_LIMIT_REACHED);
            }
            cart.addCartItem(newItem(e, total));
        } else {
            line.setQuantity(total);
            line.setUnitPriceAmount(e.priceAmount());
        }
        touch(cart);
    }

    private void checkQuantity(EditionView e, int quantity, PolicyView policy) {
        if (e != null && e.digital()) {
            if (quantity != 1) {
                throw new DomainException(ErrorCode.CART_DIGITAL_QUANTITY_INVALID);
            }
            return;
        }
        if (quantity > policy.maxItemQuantityPerLine()) {
            throw DomainException.of(ErrorCode.CART_QUANTITY_LIMIT_EXCEEDED, "maxQuantity", policy.maxItemQuantityPerLine());
        }
    }

    private static int clamp(EditionView e, int quantity, PolicyView policy) {
        return e.digital() ? 1 : Math.min(quantity, policy.maxItemQuantityPerLine());
    }

    private static CartItem newItem(EditionView e, int quantity) {
        CartItem i = new CartItem();
        i.setEditionId(e.editionId());
        i.setQuantity(quantity);
        i.setUnitPriceAmount(e.priceAmount());
        return i;
    }

    private static CartItem byEdition(Cart cart, UUID editionId) {
        return cart.getItems().stream().filter(i -> i.getEditionId().equals(editionId)).findFirst().orElse(null);
    }

    private static CartItem item(Cart cart, UUID itemId) {
        return cart.getItems().stream().filter(i -> i.getId().equals(itemId)).findFirst()
                .orElseThrow(() -> DomainException.notFound("Cart item"));
    }

    private static void touch(Cart cart) {
        cart.setLastActivityAt(Instant.now());
    }

    /** The cart to change: the ACTIVE one, created if absent; CART_LOCKED when the owner's cart is in checkout. */
    private Cart mutableCart(CallerPrincipal caller, PolicyView policy) {
        Cart cart = openCart(caller, true).orElseThrow();
        if (cart.getStatus() != CartStatus.ACTIVE) {
            throw new DomainException(ErrorCode.CART_LOCKED);
        }
        return cart;
    }

    private Optional<Cart> openCart(CallerPrincipal caller, boolean create) {
        PolicyView policy = storePolicy.defaultStorePolicy();
        if (caller.isGuest()) {
            if (!guestSessions.isActive(caller.guestSessionId())) {
                throw new DomainException(ErrorCode.CART_GUEST_SESSION_INVALID);
            }
            Optional<Cart> found = carts.findByGuestSessionIdAndStoreId(caller.guestSessionId(), policy.storeId()).stream()
                    .filter(c -> c.getStatus() == CartStatus.ACTIVE || c.getStatus() == CartStatus.CHECKING_OUT)
                    .findFirst();
            return found.isPresent() || !create ? found : Optional.of(newCart(null, caller.guestSessionId(), policy));
        }
        UUID memberId = caller.requireMember();
        Optional<Cart> found = findMemberCart(memberId, policy.storeId());
        return found.isPresent() || !create ? found : Optional.of(newCart(memberId, null, policy));
    }

    /** ACTIVE cart of the member, else the one in checkout. */
    private Optional<Cart> findMemberCart(UUID memberId, UUID storeId) {
        List<Cart> all = carts.findByMemberIdAndStoreId(memberId, storeId);
        return all.stream().filter(c -> c.getStatus() == CartStatus.ACTIVE).findFirst()
                .or(() -> all.stream().filter(c -> c.getStatus() == CartStatus.CHECKING_OUT).findFirst());
    }

    private Cart newCart(UUID memberId, UUID guestSessionId, PolicyView policy) {
        Cart c = new Cart();
        c.setMemberId(memberId);
        c.setGuestSessionId(guestSessionId);
        c.setStoreId(policy.storeId());
        c.setCurrencyId(policy.currencyId());
        c.setStatus(CartStatus.ACTIVE);
        touch(c);
        return carts.saveAndFlush(c);
    }

    private CartResponse response(Cart cart) {
        PolicyView policy = storePolicy.defaultStorePolicy();
        UUID currency = cart.getCurrencyId();
        String code = currencyCodes.codeOf(currency);
        List<CartItem> lines = cart.getItems().stream()
                .sorted(Comparator.comparing(CartItem::getCreatedAt, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(CartItem::getId, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
        List<UUID> editionIds = lines.stream().map(CartItem::getEditionId).toList();
        Map<UUID, EditionView> views = catalog.editions(editionIds, currency);
        Map<UUID, EditionSummary> summaries = catalog.editionSummaries(editionIds, currency);
        Map<UUID, BookMini> minis = catalog.bookMinis(views.values().stream().map(EditionView::bookId)
                .collect(Collectors.toSet()));

        BigDecimal subtotal = BigDecimal.ZERO;
        int quantity = 0;
        boolean unavailable = false;
        boolean priceChanges = false;
        List<CartItemResponse> items = new java.util.ArrayList<>();
        for (CartItem i : lines) {
            EditionView v = views.get(i.getEditionId());
            CartItemResponse base = itemMapper.toCartItemResponse(i, currencyCodes);
            BigDecimal current = v == null ? null : v.priceAmount();
            boolean changed = current != null && current.compareTo(i.getUnitPriceAmount()) != 0;
            boolean available = v != null && v.purchasable();
            BigDecimal line = i.getUnitPriceAmount().multiply(BigDecimal.valueOf(i.getQuantity()));
            subtotal = subtotal.add(line);
            quantity += i.getQuantity();
            unavailable |= !available;
            priceChanges |= changed;
            Money currentMoney = current == null ? null : CommonMappings.money(current, code);
            items.add(new CartItemResponse(base.id(), summaries.get(i.getEditionId()),
                    v == null ? null : minis.get(v.bookId()), base.quantity(), base.unitPrice(), currentMoney, changed,
                    CommonMappings.money(line, code), available,
                    v != null && v.digital() ? 1 : policy.maxItemQuantityPerLine()));
        }
        return new CartResponse(cart.getId(), cartMapper.toCartResponseStatus(cart.getStatus()), code, items,
                CommonMappings.money(subtotal, code), quantity, lines.size(), unavailable, priceChanges,
                cart.getVersion() == null ? 0 : cart.getVersion().intValue());
    }
}
