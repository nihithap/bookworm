package com.bookworm.engagement.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.bookworm.api.mapping.CurrencyCodes;
import com.bookworm.api.model.AddWishlistItemRequest;
import com.bookworm.api.model.CartResponse;
import com.bookworm.api.model.MoveToCartRequest;
import com.bookworm.api.model.WishlistItemResponse;
import com.bookworm.common.error.DomainException;
import com.bookworm.common.error.ErrorCode;
import com.bookworm.common.security.CallerPrincipal;
import com.bookworm.contracts.port.CartPorts.CartPort;
import com.bookworm.contracts.port.CatalogQueryPort;
import com.bookworm.contracts.port.CatalogQueryPort.EditionView;
import com.bookworm.contracts.port.StorePolicyPort;
import com.bookworm.contracts.port.StorePolicyPort.PolicyView;
import com.bookworm.engagement.domain.model.Wishlist;
import com.bookworm.engagement.domain.model.WishlistItem;
import com.bookworm.engagement.domain.repository.WishlistRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class WishlistServiceTest {

    @Mock WishlistRepository wishlists;
    @Mock CatalogQueryPort catalog;
    @Mock CartPort cart;
    @Mock StorePolicyPort storePolicy;
    @Mock CurrencyCodes currencyCodes;
    @InjectMocks WishlistService service;

    private final UUID memberId = UUID.randomUUID();
    private final UUID currency = UUID.randomUUID();
    private final UUID bookId = UUID.randomUUID();
    private final CallerPrincipal member = CallerPrincipal.member(memberId, List.of(), null);

    private Wishlist wishlist;

    @BeforeEach
    void emptyWishlist() {
        wishlist = new Wishlist();
        wishlist.setMemberId(memberId);
    }

    private void policy() {
        when(storePolicy.defaultStorePolicy()).thenReturn(new PolicyView(UUID.randomUUID(), "BOOKWORM", currency,
                true, 30, null, true, true, 10, BigDecimal.ONE, BigDecimal.ONE));
    }

    private WishlistItem itemOf(UUID book) {
        WishlistItem item = new WishlistItem();
        item.setBookId(book);
        ReflectionTestUtils.setField(item, "id", UUID.randomUUID());
        wishlist.addWishlistItem(item);
        return item;
    }

    private EditionView edition(UUID book, String price) {
        return new EditionView(UUID.randomUUID(), book, "Title", "9780000000002", "PAPERBACK", false, "IN_STOCK", true,
                new BigDecimal(price), 300);
    }

    // ---- add ----

    @Test
    void addRejectsABookThatIsNotVisible() {
        when(catalog.visibleBookIds(List.of(bookId))).thenReturn(Set.of());

        assertThatThrownBy(() -> service.add(new AddWishlistItemRequest(bookId), member))
                .isInstanceOfSatisfying(DomainException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.WISHLIST_BOOK_NOT_AVAILABLE));
        verify(wishlists, never()).saveAndFlush(any());
    }

    @Test
    void addRejectsABookAlreadyOnTheWishlistAndNamesTheExistingItem() {
        WishlistItem existing = itemOf(bookId);
        when(catalog.visibleBookIds(List.of(bookId))).thenReturn(Set.of(bookId));
        when(wishlists.findByMemberId(memberId)).thenReturn(Optional.of(wishlist));

        assertThatThrownBy(() -> service.add(new AddWishlistItemRequest(bookId), member))
                .isInstanceOfSatisfying(DomainException.class, e -> {
                    assertThat(e.code()).isEqualTo(ErrorCode.WISHLIST_ITEM_ALREADY_EXISTS);
                    assertThat(e.meta()).containsEntry("existingItemId", existing.getId());
                });
    }

    @Test
    void addRejectsAWishlistThatIsFull() {
        for (int i = 0; i < WishlistService.MAX_ITEMS; i++) {
            itemOf(UUID.randomUUID());
        }
        when(catalog.visibleBookIds(List.of(bookId))).thenReturn(Set.of(bookId));
        when(wishlists.findByMemberId(memberId)).thenReturn(Optional.of(wishlist));

        assertThatThrownBy(() -> service.add(new AddWishlistItemRequest(bookId), member))
                .isInstanceOfSatisfying(DomainException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.WISHLIST_LIMIT_REACHED));
    }

    @Test
    void addCreatesTheWishlistAndRemembersThePrice() {
        policy();
        when(catalog.visibleBookIds(List.of(bookId))).thenReturn(Set.of(bookId));
        when(wishlists.findByMemberId(memberId)).thenReturn(Optional.empty());
        when(wishlists.saveAndFlush(any(Wishlist.class))).thenAnswer(call -> call.getArgument(0));
        when(catalog.defaultEdition(bookId, currency)).thenReturn(Optional.of(edition(bookId, "199.00")));
        when(currencyCodes.codeOf(currency)).thenReturn("INR");
        when(catalog.bookSummaries(anyCollection(), any(), any())).thenReturn(Map.of());

        WishlistItemResponse response = service.add(new AddWishlistItemRequest(bookId), member);

        assertThat(response.priceWhenAdded()).isNotNull();
        assertThat(response.priceWhenAdded().amount()).isEqualTo("199.00");
        assertThat(response.priceWhenAdded().currency()).isEqualTo("INR");
        assertThat(response.priceDropped()).isFalse();
        assertThat(response.available()).isTrue();
    }

    @Test
    void addWithoutAPriceStoresNoneAndStillSucceeds() {
        policy();
        when(catalog.visibleBookIds(List.of(bookId))).thenReturn(Set.of(bookId));
        when(wishlists.findByMemberId(memberId)).thenReturn(Optional.of(wishlist));
        when(wishlists.saveAndFlush(wishlist)).thenReturn(wishlist);
        when(catalog.defaultEdition(bookId, currency)).thenReturn(Optional.empty());
        when(currencyCodes.codeOf(currency)).thenReturn("INR");
        when(catalog.bookSummaries(anyCollection(), any(), any())).thenReturn(Map.of());

        WishlistItemResponse response = service.add(new AddWishlistItemRequest(bookId), member);

        assertThat(wishlist.getItems()).singleElement().satisfies(i -> {
            assertThat(i.getBookId()).isEqualTo(bookId);
            assertThat(i.getPriceWhenAddedAmount()).isNull();
        });
        assertThat(response.priceWhenAdded()).isNull();
        assertThat(response.available()).isFalse();
    }

    @Test
    void guestsCannotUseTheWishlist() {
        CallerPrincipal guest = CallerPrincipal.guest(UUID.randomUUID(), null);

        assertThatThrownBy(() -> service.add(new AddWishlistItemRequest(bookId), guest))
                .isInstanceOfSatisfying(DomainException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.UNAUTHENTICATED));
        assertThatThrownBy(() -> service.clear(guest)).isInstanceOf(DomainException.class);
        verifyNoInteractions(wishlists, catalog, cart);
    }

    // ---- remove and clear ----

    @Test
    void removeTakesTheItemOffTheWishlist() {
        WishlistItem item = itemOf(bookId);
        UUID otherItemId = itemOf(UUID.randomUUID()).getId();
        when(wishlists.findByMemberId(memberId)).thenReturn(Optional.of(wishlist));

        service.remove(item.getId(), member);

        assertThat(wishlist.getItems()).extracting(WishlistItem::getId).containsExactly(otherItemId);
    }

    @Test
    void removeOfAnUnknownItemIsNotFound() {
        itemOf(bookId);
        when(wishlists.findByMemberId(memberId)).thenReturn(Optional.of(wishlist));

        assertThatThrownBy(() -> service.remove(UUID.randomUUID(), member))
                .isInstanceOfSatisfying(DomainException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.RESOURCE_NOT_FOUND));
    }

    @Test
    void clearEmptiesTheWishlist() {
        itemOf(bookId);
        itemOf(UUID.randomUUID());
        when(wishlists.findByMemberId(memberId)).thenReturn(Optional.of(wishlist));

        service.clear(member);

        assertThat(wishlist.getItems()).isEmpty();
    }

    // ---- move to cart ----

    @Test
    void moveToCartUsesTheGivenEditionAndKeepsTheItemByDefault() {
        WishlistItem item = itemOf(bookId);
        EditionView edition = edition(bookId, "250.00");
        CartResponse cartResponse = mock(CartResponse.class);
        policy();
        when(wishlists.findByMemberId(memberId)).thenReturn(Optional.of(wishlist));
        when(catalog.editions(List.of(edition.editionId()), currency)).thenReturn(Map.of(edition.editionId(), edition));
        when(cart.addItem(memberId, edition.editionId(), 2)).thenReturn(cartResponse);

        CartResponse result = service.moveToCart(item.getId(),
                new MoveToCartRequest(edition.editionId(), 2, false), member);

        assertThat(result).isSameAs(cartResponse);
        assertThat(wishlist.getItems()).containsExactly(item);
    }

    @Test
    void moveToCartRemovesTheItemOnRequest() {
        WishlistItem item = itemOf(bookId);
        EditionView edition = edition(bookId, "250.00");
        policy();
        when(wishlists.findByMemberId(memberId)).thenReturn(Optional.of(wishlist));
        when(catalog.editions(List.of(edition.editionId()), currency)).thenReturn(Map.of(edition.editionId(), edition));

        service.moveToCart(item.getId(), new MoveToCartRequest(edition.editionId(), null, true), member);

        verify(cart).addItem(memberId, edition.editionId(), 1);
        assertThat(wishlist.getItems()).isEmpty();
    }

    @Test
    void moveToCartRejectsAnEditionOfAnotherBook() {
        WishlistItem item = itemOf(bookId);
        EditionView foreign = edition(UUID.randomUUID(), "250.00");
        policy();
        when(wishlists.findByMemberId(memberId)).thenReturn(Optional.of(wishlist));
        when(catalog.editions(List.of(foreign.editionId()), currency)).thenReturn(Map.of(foreign.editionId(), foreign));

        assertThatThrownBy(() -> service.moveToCart(item.getId(),
                new MoveToCartRequest(foreign.editionId(), 1, false), member))
                .isInstanceOfSatisfying(DomainException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.VALIDATION_FAILED));
        verifyNoInteractions(cart);
    }

    @Test
    void moveToCartWithoutASellableEditionIsUnavailable() {
        WishlistItem item = itemOf(bookId);
        policy();
        when(wishlists.findByMemberId(memberId)).thenReturn(Optional.of(wishlist));
        when(catalog.defaultEdition(bookId, currency)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.moveToCart(item.getId(), null, member))
                .isInstanceOfSatisfying(DomainException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.CART_EDITION_UNAVAILABLE));
        verifyNoInteractions(cart);
    }
}
