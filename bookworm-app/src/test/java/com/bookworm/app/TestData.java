package com.bookworm.app;

import com.bookworm.cart.domain.model.Cart;
import com.bookworm.cart.domain.model.CartStatus;
import com.bookworm.cart.domain.repository.CartRepository;
import com.bookworm.catalog.domain.model.Author;
import com.bookworm.catalog.domain.model.Book;
import com.bookworm.catalog.domain.model.BookAuthor;
import com.bookworm.catalog.domain.model.BookCategory;
import com.bookworm.catalog.domain.model.BookStatus;
import com.bookworm.catalog.domain.model.Category;
import com.bookworm.catalog.domain.model.Edition;
import com.bookworm.catalog.domain.model.EditionPrice;
import com.bookworm.catalog.domain.model.Publisher;
import com.bookworm.catalog.domain.repository.AuthorRepository;
import com.bookworm.catalog.domain.repository.BookFormatRepository;
import com.bookworm.catalog.domain.repository.CategoryRepository;
import com.bookworm.catalog.domain.repository.CurrencyRepository;
import com.bookworm.catalog.domain.repository.LanguageRepository;
import com.bookworm.catalog.domain.repository.PublisherRepository;
import com.bookworm.fulfilment.domain.model.Carrier;
import com.bookworm.fulfilment.domain.model.Shipment;
import com.bookworm.fulfilment.domain.model.ShipmentStatus;
import com.bookworm.fulfilment.domain.model.ShippingMethod;
import com.bookworm.fulfilment.domain.repository.CarrierRepository;
import com.bookworm.fulfilment.domain.repository.ShipmentRepository;
import com.bookworm.fulfilment.domain.repository.ShippingMethodRepository;
import com.bookworm.ordering.domain.model.CheckoutSession;
import com.bookworm.ordering.domain.model.CustomerOrder;
import com.bookworm.ordering.domain.model.FulfilmentType;
import com.bookworm.ordering.domain.model.OrderLine;
import com.bookworm.ordering.domain.model.OrderStatus;
import com.bookworm.ordering.domain.repository.CheckoutSessionRepository;
import com.bookworm.ordering.domain.repository.CustomerOrderRepository;
import com.bookworm.payment.domain.model.Payment;
import com.bookworm.payment.domain.model.PaymentMethod;
import com.bookworm.payment.domain.model.PaymentStatus;
import com.bookworm.payment.domain.repository.PaymentRepository;
import com.bookworm.review.domain.model.Review;
import com.bookworm.review.domain.model.ReviewStatus;
import com.bookworm.review.domain.repository.ReviewRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/** Builds persisted test fixtures through the generated repositories. */
@Component
class TestData {

    @Autowired PublisherRepository publishers;
    @Autowired AuthorRepository authors;
    @Autowired CategoryRepository categories;
    @Autowired CurrencyRepository currencies;
    @Autowired BookFormatRepository formats;
    @Autowired LanguageRepository languages;
    @Autowired CartRepository carts;
    @Autowired CheckoutSessionRepository checkouts;
    @Autowired CustomerOrderRepository orders;
    @Autowired PaymentRepository payments;
    @Autowired ReviewRepository reviews;
    @Autowired CarrierRepository carriers;
    @Autowired ShippingMethodRepository shippingMethods;
    @Autowired ShipmentRepository shipments;

    static String unique() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }

    UUID inr() {
        return currencies.findByCode("INR").orElseThrow().getId();
    }

    // ------------------------------------------------------------------ catalog
    Publisher publisher() {
        Publisher p = new Publisher();
        p.setName("Pub " + unique());
        p.setSlug("pub-" + unique());
        return publishers.save(p);
    }

    Author author(String name) {
        Author a = new Author();
        a.setDisplayName(name);
        a.setSlug("a-" + unique());
        return authors.save(a);
    }

    Category category(String name, Category parent) {
        Category c = new Category();
        c.setName(name);
        c.setSlug("c-" + unique());
        c.setParentCategory(parent);
        return categories.save(c);
    }

    /** Unsaved book; add editions, authors and categories, then save it through {@code BookRepository}. */
    Book book(String title, BookStatus status, Publisher publisher, Instant publishedAt) {
        Book b = new Book();
        b.setTitle(title);
        b.setSlug("b-" + unique());
        b.setPublisher(publisher);
        b.setStatus(status);
        b.setPublishedAt(publishedAt);
        return b;
    }

    Edition edition(Book book, String format, String language, String price) {
        Edition e = new Edition();
        e.setFormat(formats.findByCode(format).orElseThrow());
        e.setLanguage(languages.findByIsoCode(language).orElseThrow());
        e.setIsbn13(String.valueOf(9_790_000_000_000L + ThreadLocalRandom.current().nextLong(1_000_000_000L)));
        if (!"EBOOK".equals(format)) {
            e.setWeightGrams(300);
        }
        EditionPrice p = new EditionPrice();
        p.setCurrency(currencies.findByCode("INR").orElseThrow());
        p.setAmount(new BigDecimal(price));
        e.addEditionPrice(p);
        book.addEdition(e);
        return e;
    }

    void writtenBy(Book book, Author author) {
        BookAuthor ba = new BookAuthor();
        ba.setAuthor(author);
        book.addBookAuthor(ba);
    }

    void inCategory(Book book, Category category) {
        BookCategory bc = new BookCategory();
        bc.setCategory(category);
        book.addBookCategory(bc);
    }

    // ------------------------------------------------------------------ review
    Review review(UUID bookId, UUID memberId, int rating, ReviewStatus status, String title, String body) {
        Review r = new Review();
        r.setBookId(bookId);
        r.setMemberId(memberId);
        r.setOrderId(UUID.randomUUID());
        r.setRating((short) rating);
        r.setTitle(title);
        r.setBody(body);
        r.setStatus(status);
        return reviews.save(r);
    }

    // ------------------------------------------------------------------ ordering
    CustomerOrder order(UUID memberId, UUID storeId, String orderNumber, OrderStatus status) {
        UUID currencyId = inr();
        Cart cart = new Cart();
        cart.setMemberId(memberId);
        cart.setStoreId(storeId);
        cart.setCurrencyId(currencyId);
        cart.setStatus(CartStatus.CONVERTED);          // only one ACTIVE cart per member is allowed
        cart = carts.save(cart);

        CheckoutSession cs = new CheckoutSession();
        cs.setCartId(cart.getId());
        cs.setMemberId(memberId);
        cs.setStoreId(storeId);
        cs.setCurrencyId(currencyId);
        cs.setExpiresAt(Instant.now().plusSeconds(3600));
        cs = checkouts.save(cs);

        CustomerOrder o = new CustomerOrder();
        o.setOrderNumber(orderNumber);
        o.setMemberId(memberId);
        o.setStoreId(storeId);
        o.setCheckoutSession(cs);
        o.setCurrencyId(currencyId);
        o.setStatus(status);
        OrderLine l = new OrderLine();
        l.setLineNumber((short) 1);
        l.setEditionId(UUID.randomUUID());
        l.setBookId(UUID.randomUUID());
        l.setTitleSnapshot("T");
        l.setIsbn13Snapshot("9780000000002");
        l.setFulfilmentType(FulfilmentType.PHYSICAL);
        l.setQuantity(1);
        l.setUnitPriceAmount(new BigDecimal("399.00"));
        o.addOrderLine(l);
        return orders.save(o);
    }

    // ------------------------------------------------------------------ payment
    Payment payment(UUID orderId, UUID memberId, String amount, PaymentMethod method, PaymentStatus status,
                    Instant capturedAt) {
        Payment p = new Payment();
        p.setOrderId(orderId);
        p.setMemberId(memberId);
        p.setCurrencyId(inr());
        p.setAmount(new BigDecimal(amount));
        p.setPaymentMethod(method);
        p.setStatus(status);
        p.setIdempotencyKey("idem-" + unique());
        p.setCapturedAt(capturedAt);
        return payments.save(p);
    }

    // ------------------------------------------------------------------ fulfilment
    Carrier carrier() {
        Carrier c = new Carrier();
        c.setCode("C" + unique());
        c.setName("Carrier " + unique());
        return carriers.save(c);
    }

    ShippingMethod shippingMethod() {
        ShippingMethod m = new ShippingMethod();
        m.setCode("M" + unique());
        m.setName("Method " + unique());
        return shippingMethods.save(m);
    }

    Shipment shipment(UUID orderId, Carrier carrier, ShippingMethod method, ShipmentStatus status, String tracking,
                      Instant deliveredAt) {
        Shipment s = new Shipment();
        s.setOrderId(orderId);
        s.setShipmentNumber("SH-" + unique());
        s.setShippingAddressId(UUID.randomUUID());
        s.setShippingMethod(method);
        s.setCarrier(carrier);
        s.setStatus(status);
        s.setTrackingNumber(tracking);
        s.setDeliveredAt(deliveredAt);
        return shipments.save(s);
    }
}
