package com.bookworm.engagement.application.service;

import com.bookworm.api.mapping.CommonMappings;
import com.bookworm.api.mapping.CurrencyCodes;
import com.bookworm.api.model.AddWishlistItemRequest;
import com.bookworm.api.model.BookSummary;
import com.bookworm.api.model.CartResponse;
import com.bookworm.api.model.Money;
import com.bookworm.api.model.MoveToCartRequest;
import com.bookworm.api.model.PageOfWishlistItemResponse;
import com.bookworm.api.model.WishlistItemResponse;
import com.bookworm.api.model.WishlistResponse;
import com.bookworm.common.error.DomainException;
import com.bookworm.common.error.ErrorCode;
import com.bookworm.common.security.CallerPrincipal;
import com.bookworm.contracts.port.CartPorts.CartPort;
import com.bookworm.contracts.port.CatalogQueryPort;
import com.bookworm.contracts.port.CatalogQueryPort.EditionView;
import com.bookworm.contracts.port.StorePolicyPort;
import com.bookworm.engagement.domain.model.Wishlist;
import com.bookworm.engagement.domain.model.WishlistItem;
import com.bookworm.engagement.domain.repository.WishlistRepository;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The member's wishlist (WL1 to WL5). One wishlist per member, created on first use, at most
 * {@value #MAX_ITEMS} books, each book once. The wishlist remembers the price at the time of adding so the
 * response can say whether the price dropped.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class WishlistService {

    public static final int MAX_ITEMS = 200;

    private final WishlistRepository wishlists;
    private final CatalogQueryPort catalog;
    private final CartPort cart;
    private final StorePolicyPort storePolicy;
    private final CurrencyCodes currencyCodes;

    /** WL1. {@code sort} is {@code addedAt,desc} (default, newest first) or {@code addedAt,asc}. */
    public WishlistResponse get(CallerPrincipal caller, String sort, int page, int size) {
        UUID memberId = caller.requireMember();
        Wishlist w = getOrCreate(memberId);
        Comparator<WishlistItem> byAdded = Comparator.comparing(WishlistItem::getCreatedAt);
        if (sort == null || !sort.trim().equalsIgnoreCase("addedAt,asc")) {
            byAdded = byAdded.reversed();
        }
        List<WishlistItem> all = w.getItems().stream().sorted(byAdded.thenComparing(WishlistItem::getId)).toList();
        int from = Math.min(page * size, all.size());
        List<WishlistItem> slice = all.subList(from, Math.min(from + size, all.size()));
        int totalPages = size == 0 ? 0 : (all.size() + size - 1) / size;
        PageOfWishlistItemResponse items = new PageOfWishlistItemResponse(page, size, (long) all.size(), totalPages,
                responses(slice, memberId));
        return new WishlistResponse(w.getId(), all.size(), items);
    }

    /** WL2. */
    public WishlistItemResponse add(AddWishlistItemRequest request, CallerPrincipal caller) {
        UUID memberId = caller.requireMember();
        UUID bookId = request.bookId();
        if (!catalog.visibleBookIds(List.of(bookId)).contains(bookId)) {
            throw new DomainException(ErrorCode.WISHLIST_BOOK_NOT_AVAILABLE);
        }
        Wishlist w = getOrCreate(memberId);
        Optional<WishlistItem> existing = w.getItems().stream().filter(i -> i.getBookId().equals(bookId)).findFirst();
        if (existing.isPresent()) {
            throw DomainException.of(ErrorCode.WISHLIST_ITEM_ALREADY_EXISTS, "existingItemId", existing.get().getId());
        }
        if (w.getItems().size() >= MAX_ITEMS) {
            throw new DomainException(ErrorCode.WISHLIST_LIMIT_REACHED);
        }
        UUID currency = storePolicy.defaultStorePolicy().currencyId();
        WishlistItem item = new WishlistItem();
        item.setBookId(bookId);
        catalog.defaultEdition(bookId, currency).filter(e -> e.priceAmount() != null).ifPresent(e -> {
            item.setPriceWhenAddedAmount(e.priceAmount());
            item.setCurrencyId(currency);
        });
        w.addWishlistItem(item);
        // saveAndFlush merges the item into a managed copy; the copy has the generated id
        WishlistItem saved = wishlists.saveAndFlush(w).getItems().stream()
                .filter(i -> i.getBookId().equals(bookId)).findFirst().orElseThrow();
        log.info("Book {} added to wishlist of member {}", bookId, memberId);
        return responses(List.of(saved), memberId).get(0);
    }

    /** WL3. */
    public void clear(CallerPrincipal caller) {
        UUID memberId = caller.requireMember();
        Wishlist w = getOrCreate(memberId);
        int n = w.getItems().size();
        List.copyOf(w.getItems()).forEach(w::removeWishlistItem);
        log.info("Wishlist of member {} cleared ({} items)", memberId, n);
    }

    /** WL4. */
    public void remove(UUID itemId, CallerPrincipal caller) {
        UUID memberId = caller.requireMember();
        Wishlist w = getOrCreate(memberId);
        w.removeWishlistItem(item(w, itemId));
        log.info("Wishlist item {} removed by member {}", itemId, memberId);
    }

    /**
     * WL5. Adds the book to the cart and returns the cart. With no {@code editionId} the cheapest sellable edition is used;
     * {@code quantity} defaults to 1. The item leaves the wishlist when {@code removeFromWishlist} is true.
     */
    public CartResponse moveToCart(UUID itemId, MoveToCartRequest request, CallerPrincipal caller) {
        UUID memberId = caller.requireMember();
        Wishlist w = getOrCreate(memberId);
        WishlistItem item = item(w, itemId);
        UUID currency = storePolicy.defaultStorePolicy().currencyId();

        UUID editionId = request == null ? null : request.editionId();
        EditionView edition;
        if (editionId != null) {
            edition = catalog.editions(List.of(editionId), currency).get(editionId);
            if (edition == null || !edition.bookId().equals(item.getBookId())) {
                throw new DomainException(ErrorCode.VALIDATION_FAILED, "The edition does not belong to this book",
                        Map.of("field", "editionId"));
            }
        } else {
            edition = catalog.defaultEdition(item.getBookId(), currency).orElseThrow(
                    () -> new DomainException(ErrorCode.CART_EDITION_UNAVAILABLE));
        }
        int quantity = request == null || request.quantity() == null ? 1 : request.quantity();
        CartResponse cartResponse = cart.addItem(memberId, edition.editionId(), quantity);
        if (request != null && Boolean.TRUE.equals(request.removeFromWishlist())) {
            w.removeWishlistItem(item);
        }
        log.info("Wishlist item {} moved to cart by member {}", itemId, memberId);
        return cartResponse;
    }

    // ------------------------------------------------------------------

    private Wishlist getOrCreate(UUID memberId) {
        return wishlists.findByMemberId(memberId).orElseGet(() -> {
            Wishlist w = new Wishlist();
            w.setMemberId(memberId);
            return wishlists.saveAndFlush(w);
        });
    }

    private static WishlistItem item(Wishlist w, UUID itemId) {
        return w.getItems().stream().filter(i -> i.getId().equals(itemId)).findFirst()
                .orElseThrow(() -> DomainException.notFound("Wishlist item")); // also hides other members' items
    }

    private List<WishlistItemResponse> responses(List<WishlistItem> items, UUID memberId) {
        if (items.isEmpty()) {
            return List.of();
        }
        UUID currency = storePolicy.defaultStorePolicy().currencyId();
        String code = currencyCodes.codeOf(currency);
        List<UUID> bookIds = items.stream().map(WishlistItem::getBookId).toList();
        Map<UUID, BookSummary> books = catalog.bookSummaries(bookIds, currency, memberId);
        return items.stream().map(i -> {
            BookSummary book = books.get(i.getBookId());
            EditionView def = catalog.defaultEdition(i.getBookId(), currency).orElse(null);
            BigDecimal now = def == null ? null : def.priceAmount();
            Money current = now == null ? null : CommonMappings.money(now, code);
            Money added = i.getPriceWhenAddedAmount() == null ? null
                    : CommonMappings.money(i.getPriceWhenAddedAmount(), currencyCodes.codeOf(i.getCurrencyId()));
            boolean dropped = now != null && i.getPriceWhenAddedAmount() != null
                    && i.getCurrencyId() != null && i.getCurrencyId().equals(currency)
                    && now.compareTo(i.getPriceWhenAddedAmount()) < 0;
            boolean available = def != null && def.purchasable();
            return new WishlistItemResponse(i.getId(), book, i.getCreatedAt(), added, current, dropped, available);
        }).toList();
    }
}
