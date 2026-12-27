package com.bookworm.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bookworm.catalog.domain.model.Author;
import com.bookworm.catalog.domain.model.Book;
import com.bookworm.catalog.domain.model.BookStatus;
import com.bookworm.catalog.domain.model.Category;
import com.bookworm.catalog.domain.model.Edition;
import com.bookworm.catalog.domain.model.Publisher;
import com.bookworm.catalog.domain.model.SalesCatalogBook;
import com.bookworm.catalog.domain.repository.BookRepository;
import com.bookworm.catalog.domain.repository.BookSearchCriteria;
import com.bookworm.catalog.domain.repository.BookSearchRepository;
import com.bookworm.catalog.domain.repository.BookSort;
import com.bookworm.catalog.domain.repository.SalesCatalogBookRepository;
import com.bookworm.fulfilment.domain.model.Carrier;
import com.bookworm.fulfilment.domain.model.Shipment;
import com.bookworm.fulfilment.domain.model.ShipmentStatus;
import com.bookworm.fulfilment.domain.model.ShippingMethod;
import com.bookworm.fulfilment.domain.repository.ShipmentSearchCriteria;
import com.bookworm.fulfilment.domain.repository.ShipmentSearchRepository;
import com.bookworm.ordering.domain.model.CustomerOrder;
import com.bookworm.ordering.domain.model.OrderStatus;
import com.bookworm.ordering.domain.repository.OrderSearchCriteria;
import com.bookworm.ordering.domain.repository.OrderSearchRepository;
import com.bookworm.payment.domain.model.Payment;
import com.bookworm.payment.domain.model.PaymentMethod;
import com.bookworm.payment.domain.model.PaymentStatus;
import com.bookworm.payment.domain.repository.PaymentSearchCriteria;
import com.bookworm.payment.domain.repository.PaymentSearchRepository;
import com.bookworm.review.domain.model.Review;
import com.bookworm.review.domain.model.ReviewStatus;
import com.bookworm.review.domain.repository.ReviewSearchCriteria;
import com.bookworm.review.domain.repository.ReviewSearchRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

/** The five custom search ports against a real PostgreSQL 16. Every test works on its own uniquely tagged rows. */
@IntegrationTest
class SearchRepositoryTest {

    @Autowired TestData data;
    @Autowired BookRepository books;
    @Autowired SalesCatalogBookRepository salesCatalogBooks;
    @Autowired BookSearchRepository bookSearch;
    @Autowired OrderSearchRepository orderSearch;
    @Autowired ReviewSearchRepository reviewSearch;
    @Autowired ShipmentSearchRepository shipmentSearch;
    @Autowired PaymentSearchRepository paymentSearch;

    static final PageRequest FIRST_50 = PageRequest.of(0, 50);

    static List<String> titles(Page<Book> page) {
        return page.getContent().stream().map(Book::getTitle).toList();
    }

    // ---------------------------------------------------------------- books
    /** Fixture: four books tagged in their titles. */
    record Shelf(String tag, Publisher publisher, Author ann, Author bob, Category c1, Category c2,
                 Book alpha, Book beta, Book gamma, Book delta, UUID salesCatalogId, String alphaIsbn) {
    }

    Shelf shelf() {
        String tag = TestData.unique();
        Publisher pub = data.publisher();
        Author ann = data.author("Ann" + tag);
        Author bob = data.author("Bob" + tag);
        Category c1 = data.category("C1 " + tag, null);
        Category c2 = data.category("C2 " + tag, null);
        Instant now = Instant.now();

        Book alpha = data.book("Alpha " + tag, BookStatus.PUBLISHED, pub, now.minus(3, ChronoUnit.DAYS));
        Edition alphaPaper = data.edition(alpha, "PAPERBACK", "en", "250.00");
        data.edition(alpha, "EBOOK", "hi", "100.00");
        data.writtenBy(alpha, ann);
        data.inCategory(alpha, c1);

        Book beta = data.book("Beta " + tag, BookStatus.PUBLISHED, pub, now.minus(2, ChronoUnit.DAYS));
        data.edition(beta, "PAPERBACK", "hi", "400.00");
        data.writtenBy(beta, bob);
        data.inCategory(beta, c1);

        Book gamma = data.book("Gamma " + tag, BookStatus.DRAFT, pub, null);
        data.edition(gamma, "PAPERBACK", "en", "150.00");
        data.writtenBy(gamma, ann);
        data.inCategory(gamma, c2);

        Book delta = data.book("Delta " + tag, BookStatus.PUBLISHED, pub, now.minus(1, ChronoUnit.DAYS));
        data.edition(delta, "EBOOK", "en", "90.00");
        data.writtenBy(delta, bob);
        data.inCategory(delta, c2);

        alpha = books.save(alpha);
        beta = books.save(beta);
        gamma = books.save(gamma);
        delta = books.save(delta);

        UUID catalog = UUID.randomUUID();
        for (Book b : List.of(alpha, beta)) {
            SalesCatalogBook scb = new SalesCatalogBook();
            scb.setSalesCatalogId(catalog);
            scb.setBook(b);
            salesCatalogBooks.save(scb);
        }
        return new Shelf(tag, pub, ann, bob, c1, c2, alpha, beta, gamma, delta, catalog, alphaPaper.getIsbn13());
    }

    @Test
    void bookSearchByTextStatusCategoryAuthorAndSalesCatalog() {
        Shelf s = shelf();
        BookSearchCriteria all = BookSearchCriteria.builder().text(s.tag()).sort(BookSort.TITLE).build();

        assertThat(titles(bookSearch.search(all, FIRST_50)))
                .containsExactly("Alpha " + s.tag(), "Beta " + s.tag(), "Delta " + s.tag(), "Gamma " + s.tag());

        Page<Book> published = bookSearch.search(all.toBuilder().status(BookStatus.PUBLISHED).build(), FIRST_50);
        assertThat(published.getTotalElements()).isEqualTo(3);
        assertThat(titles(published)).doesNotContain("Gamma " + s.tag());

        // browse by category: caller passes the (already expanded) category ids
        assertThat(titles(bookSearch.search(all.toBuilder().categoryIds(Set.of(s.c2().getId())).build(), FIRST_50)))
                .containsExactly("Delta " + s.tag(), "Gamma " + s.tag());
        assertThat(titles(bookSearch.search(all.toBuilder().categoryIds(Set.of(s.c1().getId(), s.c2().getId())).build(), FIRST_50)))
                .hasSize(4);

        assertThat(titles(bookSearch.search(all.toBuilder().authorId(s.ann().getId()).build(), FIRST_50)))
                .containsExactly("Alpha " + s.tag(), "Gamma " + s.tag());

        // browse by entitlement: only books in the sales catalogs the member may see
        assertThat(titles(bookSearch.search(all.toBuilder().salesCatalogIds(Set.of(s.salesCatalogId())).build(), FIRST_50)))
                .containsExactly("Alpha " + s.tag(), "Beta " + s.tag());
        assertThat(bookSearch.search(all.toBuilder().salesCatalogIds(Set.of(UUID.randomUUID())).build(), FIRST_50)
                .getTotalElements()).isZero();

        assertThat(titles(bookSearch.search(all.toBuilder().publisherId(s.publisher().getId()).text(null).build(), FIRST_50)))
                .hasSize(4);
    }

    @Test
    void bookSearchTextMatchesAuthorNameIsbnAndIgnoresCase() {
        Shelf s = shelf();
        // author display name, case-insensitive
        BookSearchCriteria byAuthor = BookSearchCriteria.builder().text(("ann" + s.tag()).toUpperCase()).sort(BookSort.TITLE).build();
        assertThat(titles(bookSearch.search(byAuthor, FIRST_50))).containsExactly("Alpha " + s.tag(), "Gamma " + s.tag());
        // exact ISBN-13
        BookSearchCriteria byIsbn = BookSearchCriteria.builder().text(s.alphaIsbn()).build();
        assertThat(titles(bookSearch.search(byIsbn, FIRST_50))).containsExactly("Alpha " + s.tag());
        // wildcard characters are literals, not patterns
        assertThat(bookSearch.search(BookSearchCriteria.builder().text("%" + s.tag()).build(), FIRST_50)
                .getTotalElements()).isZero();
    }

    @Test
    void bookSearchEditionFiltersMustHoldOnTheSameEdition() {
        Shelf s = shelf();
        UUID inr = data.inr();
        BookSearchCriteria base = BookSearchCriteria.builder().text(s.tag()).currencyId(inr).build();

        // Alpha has a paperback in English (250) and an eBook in Hindi (100); no single edition is a Hindi paperback <= 300
        BookSearchCriteria hindiPaperbackCheap = base.toBuilder().formatCode("PAPERBACK").languageCode("hi")
                .maxPrice(new BigDecimal("300")).build();
        assertThat(bookSearch.search(hindiPaperbackCheap, FIRST_50).getTotalElements()).isZero();
        // Beta's Hindi paperback costs 400
        assertThat(titles(bookSearch.search(hindiPaperbackCheap.toBuilder().maxPrice(new BigDecimal("500")).build(), FIRST_50)))
                .containsExactly("Beta " + s.tag());
        // price window on one edition
        BookSearchCriteria window = base.toBuilder().minPrice(new BigDecimal("95")).maxPrice(new BigDecimal("260")).build();
        assertThat(titles(bookSearch.search(window.toBuilder().sort(BookSort.TITLE).build(), FIRST_50)))
                .containsExactly("Alpha " + s.tag(), "Gamma " + s.tag());
        assertThat(titles(bookSearch.search(base.toBuilder().formatCode("EBOOK").languageCode("hi").build(), FIRST_50)))
                .containsExactly("Alpha " + s.tag());
        assertThat(titles(bookSearch.search(base.toBuilder().formatCode("EBOOK").maxPrice(new BigDecimal("95")).sort(BookSort.TITLE).build(), FIRST_50)))
                .containsExactly("Delta " + s.tag());
        // an expired price is not matched
        assertThat(bookSearch.search(window.toBuilder().priceAt(Instant.now().minus(365, ChronoUnit.DAYS)).build(), FIRST_50)
                .getTotalElements()).isZero();
        assertThatThrownBy(() -> BookSearchCriteria.builder().minPrice(BigDecimal.ONE).build())
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void bookSearchSortsPagesAndCountsExactly() {
        Shelf s = shelf();
        BookSearchCriteria published = BookSearchCriteria.builder().text(s.tag()).status(BookStatus.PUBLISHED)
                .currencyId(data.inr()).build();

        // lowest price per book: Delta 90, Alpha 100, Beta 400
        assertThat(titles(bookSearch.search(published.toBuilder().sort(BookSort.PRICE_LOW_HIGH).build(), FIRST_50)))
                .containsExactly("Delta " + s.tag(), "Alpha " + s.tag(), "Beta " + s.tag());
        assertThat(titles(bookSearch.search(published.toBuilder().sort(BookSort.PRICE_HIGH_LOW).build(), FIRST_50)))
                .containsExactly("Beta " + s.tag(), "Alpha " + s.tag(), "Delta " + s.tag());
        assertThat(titles(bookSearch.search(published.toBuilder().sort(BookSort.NEWEST).build(), FIRST_50)))
                .containsExactly("Delta " + s.tag(), "Beta " + s.tag(), "Alpha " + s.tag());

        // paging: the count is exact even though every filter is an EXISTS subquery
        BookSearchCriteria byTitle = published.toBuilder().sort(BookSort.TITLE).build();
        Page<Book> first = bookSearch.search(byTitle, PageRequest.of(0, 2));
        Page<Book> second = bookSearch.search(byTitle, PageRequest.of(1, 2));
        assertThat(first.getTotalElements()).isEqualTo(3);
        assertThat(first.getTotalPages()).isEqualTo(2);
        assertThat(titles(first)).containsExactly("Alpha " + s.tag(), "Beta " + s.tag());
        assertThat(titles(second)).containsExactly("Delta " + s.tag());
        assertThat(second.hasNext()).isFalse();

        // a Sort on the Pageable wins over the criteria's sort
        assertThat(titles(bookSearch.search(byTitle, PageRequest.of(0, 50, Sort.by(Sort.Direction.DESC, "title")))))
                .containsExactly("Delta " + s.tag(), "Beta " + s.tag(), "Alpha " + s.tag());
    }

    @Test
    void bookFullTextSearchRanksAndHidesDeletedBooks() {
        Shelf s = shelf();
        Page<Book> hits = books.fullTextSearch(s.tag(), PageRequest.of(0, 10));
        assertThat(hits.getTotalElements()).isEqualTo(4);
        assertThat(books.fullTextSearch(s.tag() + "nomatch", PageRequest.of(0, 10)).getTotalElements()).isZero();

        books.delete(books.findById(s.gamma().getId()).orElseThrow());
        assertThat(books.fullTextSearch(s.tag(), PageRequest.of(0, 2)).getTotalElements()).isEqualTo(3);
    }

    // ---------------------------------------------------------------- reviews
    @Test
    void reviewSearchCombinesFilters() {
        UUID book = UUID.randomUUID(), other = UUID.randomUUID(), m1 = UUID.randomUUID(), m2 = UUID.randomUUID();
        UUID m3 = UUID.randomUUID(), m4 = UUID.randomUUID();
        Review good = data.review(book, m1, 5, ReviewStatus.PUBLISHED, "Loved it", "Great plot");
        Review mixed = data.review(book, m2, 3, ReviewStatus.PUBLISHED, "Mixed", "Plot dragged");
        Review pending = data.review(book, m3, 4, ReviewStatus.PENDING_MODERATION, "Pending", "Waiting");
        Review percent = data.review(book, m4, 1, ReviewStatus.PUBLISHED, "100% waste", "never again");
        data.review(other, m1, 5, ReviewStatus.PUBLISHED, "Other book", "x");

        ReviewSearchCriteria forBook = ReviewSearchCriteria.builder().bookId(book).build();
        assertThat(reviewSearch.search(forBook, FIRST_50).getTotalElements()).isEqualTo(4);

        assertThat(ids(reviewSearch.search(forBook.toBuilder().statuses(Set.of(ReviewStatus.PUBLISHED)).build(), FIRST_50)))
                .containsExactlyInAnyOrder(good.getId(), mixed.getId(), percent.getId());
        assertThat(ids(reviewSearch.search(forBook.toBuilder().minRating((short) 4).build(), FIRST_50)))
                .containsExactlyInAnyOrder(good.getId(), pending.getId());
        assertThat(ids(reviewSearch.search(forBook.toBuilder().minRating((short) 2).maxRating((short) 4).build(), FIRST_50)))
                .containsExactlyInAnyOrder(mixed.getId(), pending.getId());
        assertThat(ids(reviewSearch.search(ReviewSearchCriteria.builder().memberId(m1).bookId(book).build(), FIRST_50)))
                .containsExactly(good.getId());
        // text matches title or body, ignoring case
        assertThat(ids(reviewSearch.search(forBook.toBuilder().text("PLOT").build(), FIRST_50)))
                .containsExactlyInAnyOrder(good.getId(), mixed.getId());
        // '%' is literal
        assertThat(ids(reviewSearch.search(forBook.toBuilder().text("100%").build(), FIRST_50))).containsExactly(percent.getId());
        assertThat(reviewSearch.search(forBook.toBuilder().text("%").build(), FIRST_50).getTotalElements()).isEqualTo(1);
        assertThat(reviewSearch.search(forBook.toBuilder().text("_").build(), FIRST_50).getTotalElements()).isZero();

        Page<Review> page = reviewSearch.search(forBook,
                PageRequest.of(0, 3, Sort.by(Sort.Direction.DESC, "rating")));
        assertThat(page.getTotalElements()).isEqualTo(4);
        assertThat(page.getContent()).extracting(Review::getRating).containsExactly((short) 5, (short) 4, (short) 3);

        Instant after = Instant.now().plusSeconds(60);
        assertThat(reviewSearch.search(forBook.toBuilder().createdFrom(after).build(), FIRST_50).getTotalElements()).isZero();
        assertThat(reviewSearch.search(forBook.toBuilder().createdTo(after).build(), FIRST_50).getTotalElements()).isEqualTo(4);
        assertThatThrownBy(() -> ReviewSearchCriteria.builder().minRating((short) 5).maxRating((short) 1).build())
                .isInstanceOf(IllegalArgumentException.class);
    }

    static List<UUID> ids(Page<? extends com.bookworm.common.persistence.AuditedEntity> page) {
        return page.getContent().stream().map(com.bookworm.common.persistence.AuditedEntity::getId).collect(java.util.stream.Collectors.toList());
    }

    // ---------------------------------------------------------------- orders
    @Test
    void orderSearchFiltersByMemberStatusNumberAndDate() throws InterruptedException {
        UUID member = UUID.randomUUID(), store = UUID.randomUUID();
        String tag = TestData.unique();
        CustomerOrder first = data.order(member, store, "ORD-" + tag + "-A", OrderStatus.CONFIRMED);
        Thread.sleep(40);
        Instant between = Instant.now();
        Thread.sleep(40);
        CustomerOrder second = data.order(member, store, "ORD-" + tag + "-B", OrderStatus.CANCELLED);
        CustomerOrder third = data.order(member, store, "XYZ-" + tag, OrderStatus.CONFIRMED);
        data.order(UUID.randomUUID(), store, "ORD-" + tag + "-Z", OrderStatus.CONFIRMED);   // another member

        OrderSearchCriteria mine = OrderSearchCriteria.builder().memberId(member).build();
        assertThat(orderSearch.search(mine, FIRST_50).getTotalElements()).isEqualTo(3);
        assertThat(orderSearch.search(OrderSearchCriteria.builder().storeId(store).orderNumber(tag).build(), FIRST_50)
                .getTotalElements()).isEqualTo(4);

        assertThat(orderIds(orderSearch.search(mine.toBuilder().statuses(Set.of(OrderStatus.CONFIRMED)).build(), FIRST_50)))
                .containsExactlyInAnyOrder(first.getId(), third.getId());
        assertThat(orderIds(orderSearch.search(mine.toBuilder().orderNumber("ord-" + tag).build(), FIRST_50)))
                .containsExactlyInAnyOrder(first.getId(), second.getId());
        assertThat(orderIds(orderSearch.search(mine.toBuilder().createdFrom(between).build(), FIRST_50)))
                .containsExactlyInAnyOrder(second.getId(), third.getId());
        assertThat(orderIds(orderSearch.search(mine.toBuilder().createdTo(between).build(), FIRST_50)))
                .containsExactly(first.getId());

        Page<CustomerOrder> newestFirst = orderSearch.search(mine, PageRequest.of(0, 2, Sort.by(Sort.Direction.DESC, "createdAt")));
        assertThat(newestFirst.getTotalElements()).isEqualTo(3);
        assertThat(newestFirst.getTotalPages()).isEqualTo(2);
        assertThat(orderIds(newestFirst)).containsExactly(third.getId(), second.getId());
    }

    static List<UUID> orderIds(Page<CustomerOrder> page) {
        return page.getContent().stream().map(CustomerOrder::getId).toList();
    }

    // ---------------------------------------------------------------- payments
    @Test
    void paymentSearchFiltersByStatusMethodAmountAndCaptureTime() {
        UUID order = UUID.randomUUID(), member = UUID.randomUUID();
        Instant t0 = Instant.now().minus(2, ChronoUnit.HOURS);
        Payment card = data.payment(order, member, "500.00", PaymentMethod.CARD, PaymentStatus.CAPTURED, t0);
        Payment upi = data.payment(order, member, "150.00", PaymentMethod.UPI, PaymentStatus.CAPTURED, t0.plus(1, ChronoUnit.HOURS));
        Payment failed = data.payment(order, member, "150.00", PaymentMethod.CARD, PaymentStatus.FAILED, null);

        PaymentSearchCriteria forOrder = PaymentSearchCriteria.builder().orderId(order).build();
        assertThat(paymentSearch.search(forOrder, FIRST_50).getTotalElements()).isEqualTo(3);
        assertThat(paymentIds(paymentSearch.search(forOrder.toBuilder().statuses(Set.of(PaymentStatus.CAPTURED)).build(), FIRST_50)))
                .containsExactlyInAnyOrder(card.getId(), upi.getId());
        assertThat(paymentIds(paymentSearch.search(forOrder.toBuilder().methods(Set.of(PaymentMethod.CARD)).build(), FIRST_50)))
                .containsExactlyInAnyOrder(card.getId(), failed.getId());
        assertThat(paymentIds(paymentSearch.search(forOrder.toBuilder().minAmount(new BigDecimal("200")).build(), FIRST_50)))
                .containsExactly(card.getId());
        assertThat(paymentIds(paymentSearch.search(forOrder.toBuilder().maxAmount(new BigDecimal("150")).build(), FIRST_50)))
                .containsExactlyInAnyOrder(upi.getId(), failed.getId());
        assertThat(paymentIds(paymentSearch.search(
                forOrder.toBuilder().capturedFrom(t0.plus(30, ChronoUnit.MINUTES)).capturedTo(t0.plus(90, ChronoUnit.MINUTES)).build(),
                FIRST_50))).containsExactly(upi.getId());
        assertThat(paymentIds(paymentSearch.search(PaymentSearchCriteria.builder().memberId(member).build(),
                PageRequest.of(0, 1, Sort.by("amount"))))).hasSize(1);
        assertThatThrownBy(() -> PaymentSearchCriteria.builder().minAmount(BigDecimal.TEN).maxAmount(BigDecimal.ONE).build())
                .isInstanceOf(IllegalArgumentException.class);
    }

    static List<UUID> paymentIds(Page<Payment> page) {
        return page.getContent().stream().map(Payment::getId).toList();
    }

    // ---------------------------------------------------------------- shipments
    @Test
    void shipmentSearchFiltersByCarrierMethodTrackingStatusAndDelivery() {
        UUID order = UUID.randomUUID();
        Carrier c1 = data.carrier(), c2 = data.carrier();
        ShippingMethod standard = data.shippingMethod(), express = data.shippingMethod();
        String tracking = "TRK" + TestData.unique();
        Instant delivered = Instant.now().minus(1, ChronoUnit.DAYS);
        Shipment a = data.shipment(order, c1, standard, ShipmentStatus.DELIVERED, tracking, delivered);
        Shipment b = data.shipment(order, c2, express, ShipmentStatus.IN_TRANSIT, "TRK" + TestData.unique(), null);
        Shipment c = data.shipment(order, c2, standard, ShipmentStatus.CREATED, null, null);

        ShipmentSearchCriteria forOrder = ShipmentSearchCriteria.builder().orderId(order).build();
        assertThat(shipmentSearch.search(forOrder, FIRST_50).getTotalElements()).isEqualTo(3);
        assertThat(shipmentIds(shipmentSearch.search(forOrder.toBuilder().carrierId(c2.getId()).build(), FIRST_50)))
                .containsExactlyInAnyOrder(b.getId(), c.getId());
        assertThat(shipmentIds(shipmentSearch.search(forOrder.toBuilder().shippingMethodId(standard.getId()).build(), FIRST_50)))
                .containsExactlyInAnyOrder(a.getId(), c.getId());
        assertThat(shipmentIds(shipmentSearch.search(forOrder.toBuilder().statuses(Set.of(ShipmentStatus.IN_TRANSIT, ShipmentStatus.CREATED)).build(), FIRST_50)))
                .containsExactlyInAnyOrder(b.getId(), c.getId());
        assertThat(shipmentIds(shipmentSearch.search(ShipmentSearchCriteria.builder().trackingNumber(tracking).build(), FIRST_50)))
                .containsExactly(a.getId());
        assertThat(shipmentSearch.search(ShipmentSearchCriteria.builder().trackingNumber("  ").orderId(order).build(), FIRST_50)
                .getTotalElements()).isEqualTo(3);                                  // blank tracking number means no filter
        assertThat(shipmentIds(shipmentSearch.search(forOrder.toBuilder().deliveredFrom(delivered.minusSeconds(60)).deliveredTo(delivered.plusSeconds(60)).build(), FIRST_50)))
                .containsExactly(a.getId());
        assertThat(shipmentSearch.search(forOrder.toBuilder().deliveredFrom(Instant.now()).build(), FIRST_50).getTotalElements()).isZero();
    }

    static List<UUID> shipmentIds(Page<Shipment> page) {
        return page.getContent().stream().map(Shipment::getId).toList();
    }
}
