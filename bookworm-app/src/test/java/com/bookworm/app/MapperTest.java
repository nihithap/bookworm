package com.bookworm.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;

import com.bookworm.api.mapping.CurrencyCodes;
import com.bookworm.api.model.AddressResponse;
import com.bookworm.api.model.CartResponse;
import com.bookworm.api.model.CategoryRequest;
import com.bookworm.api.model.EditionUpdateRequest;
import com.bookworm.api.model.Money;
import com.bookworm.api.model.PageOfBookSummary;
import com.bookworm.cart.domain.model.Cart;
import com.bookworm.cart.domain.model.CartItem;
import com.bookworm.cart.domain.model.CartStatus;
import com.bookworm.cart.web.mapper.CartMapper;
import com.bookworm.catalog.domain.model.Book;
import com.bookworm.catalog.domain.model.Category;
import com.bookworm.catalog.domain.model.Edition;
import com.bookworm.catalog.domain.model.Language;
import com.bookworm.catalog.domain.model.Publisher;
import com.bookworm.catalog.web.mapper.BookMapper;
import com.bookworm.catalog.web.mapper.CategoryMapper;
import com.bookworm.catalog.web.mapper.EditionMapper;
import com.bookworm.catalog.web.mapper.LanguageMapper;
import com.bookworm.identity.domain.model.Address;
import com.bookworm.identity.web.mapper.AddressMapper;

/** Entity <-> DTO mapping rules: names, money, enums, null safety, request update semantics, paging. */
@IntegrationTest
class MapperTest {

    @Autowired CartMapper carts;
    @Autowired CategoryMapper categories;
    @Autowired EditionMapper editions;
    @Autowired LanguageMapper languages;
    @Autowired AddressMapper addresses;
    @Autowired BookMapper books;

    private final UUID inr = UUID.randomUUID();
    private final CurrencyCodes codes = id -> {
        if (!id.equals(inr)) throw new IllegalStateException("unknown currency " + id);
        return "INR";
    };

    private static <T> T withId(T entity) {
        ReflectionTestUtils.setField(entity, "id", UUID.randomUUID());
        return entity;
    }

    @Test
    void moneyEnumAndNestedCollectionAreMapped() {
        Cart cart = withId(new Cart());
        cart.setCurrencyId(inr);
        cart.setStatus(CartStatus.CHECKING_OUT);          // no API equivalent of its own: ValueMapping to LOCKED
        CartItem item = withId(new CartItem());
        item.setCart(cart);
        item.setEditionId(UUID.randomUUID());
        item.setQuantity(2);
        item.setUnitPriceAmount(new BigDecimal("399.5"));
        cart.getItems().add(item);

        CartResponse r = carts.toCartResponse(cart, codes);

        assertEquals(cart.getId(), r.id());
        assertEquals(CartResponse.Status.LOCKED, r.status());
        assertEquals("INR", r.currency());
        assertEquals(1, r.items().size());
        assertEquals(new Money("399.50", "INR"), r.items().get(0).unitPrice());
        assertEquals(2, r.items().get(0).quantity());
        assertNull(r.subtotal(), "computed totals are filled by the application service");
    }

    @Test
    void everyDomainCartStatusHasAnApiStatus() {
        for (CartStatus s : CartStatus.values()) {
            Cart c = new Cart();
            c.setStatus(s);
            c.setCurrencyId(inr);
            assertTrue(carts.toCartResponse(c, codes).status() != null, s.name());
        }
    }

    @Test
    void nullInputsGiveNullOrEmpty() {
        assertNull(carts.toCartResponse(null, codes));
        assertTrue(carts.toCartResponseList(null, codes).isEmpty());
        assertNull(categories.toEntity((CategoryRequest) null));
        assertNull(categories.toCategoryResponse(null));
    }

    @Test
    void renamedAndIsPrefixedPropertiesAreMapped() {
        Language l = withId(new Language());
        l.setIsoCode("en");
        l.setName("English");
        assertEquals("en", languages.toLanguageResponse(l).code());

        Address a = withId(new Address());
        a.setDefault(true);
        a.setLine1("1 Main St");
        AddressResponse ar = addresses.toAddressResponse(a);
        assertTrue(ar.isDefault());
        assertEquals("1 Main St", ar.line1());
    }

    @Test
    void createRequestIsTrimmedAndBlankBecomesNull() {
        Category c = categories.toEntity(new CategoryRequest("  Fiction ", "   ", null, 7));
        assertEquals("Fiction", c.getName());
        assertNull(c.getSlug());
        assertEquals(7, c.getSortOrder());
        assertNull(c.getId(), "the mapper never writes the id");
    }

    @Test
    void putUpdateClearsAbsentOptionalValues() {
        Category existing = withId(new Category());
        UUID id = existing.getId();
        existing.setName("Old");
        existing.setSlug("old-slug");
        categories.update(new CategoryRequest("New", null, null, 3), existing);
        assertEquals("New", existing.getName());
        assertNull(existing.getSlug());
        assertEquals(3, existing.getSortOrder());
        assertEquals(id, existing.getId());
    }

    @Test
    void patchUpdateKeepsAbsentValues() {
        Edition e = withId(new Edition());
        e.setPageCount(300);
        e.setWeightGrams(450);
        e.setPublicationDate(LocalDate.of(2020, 1, 1));
        editions.update(new EditionUpdateRequest(null, 320, null, null), e);
        assertEquals(320, e.getPageCount());
        assertEquals(450, e.getWeightGrams());
        assertEquals(LocalDate.of(2020, 1, 1), e.getPublicationDate());
    }

    @Test
    void pageEnvelopeCarriesSpringPageMetadata() {
        Publisher p = withId(new Publisher());
        p.setName("Penguin");
        Book b = withId(new Book());
        b.setTitle("Dune");
        b.setSlug("dune");
        b.setPublisher(p);
        PageOfBookSummary page = books.toPageOfBookSummary(new PageImpl<>(List.of(b), PageRequest.of(2, 10), 35));
        assertEquals(2, page.page());
        assertEquals(10, page.size());
        assertEquals(35L, page.totalElements());
        assertEquals(4, page.totalPages());
        assertEquals("Dune", page.content().get(0).title());
        assertEquals("Penguin", page.content().get(0).publisher().name());
        assertNull(books.toPageOfBookSummary(null));
    }
}
