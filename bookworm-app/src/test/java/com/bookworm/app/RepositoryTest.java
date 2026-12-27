package com.bookworm.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bookworm.cart.domain.model.Cart;
import com.bookworm.cart.domain.model.CartStatus;
import com.bookworm.cart.domain.repository.CartRepository;
import com.bookworm.catalog.domain.model.Book;
import com.bookworm.catalog.domain.model.BookStatus;
import com.bookworm.catalog.domain.model.Category;
import com.bookworm.catalog.domain.model.Edition;
import com.bookworm.catalog.domain.model.EditionPrice;
import com.bookworm.catalog.domain.model.Publisher;
import com.bookworm.catalog.domain.repository.BookRepository;
import com.bookworm.catalog.domain.repository.CategoryRepository;
import com.bookworm.catalog.domain.repository.EditionPriceRepository;
import com.bookworm.common.persistence.AppendOnlyRepository;
import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.common.persistence.Specs;
import com.bookworm.identity.domain.model.AuthSession;
import com.bookworm.identity.domain.model.Member;
import com.bookworm.identity.domain.repository.AuthSessionRepository;
import com.bookworm.identity.domain.repository.MemberRepository;
import com.bookworm.ordering.domain.model.CustomerOrder;
import com.bookworm.ordering.domain.model.OrderStatus;
import com.bookworm.ordering.domain.model.OrderTotal;
import com.bookworm.ordering.domain.repository.CustomerOrderRepository;
import com.bookworm.ordering.domain.repository.OrderTotalRepository;
import com.bookworm.platform.audit.AuditAction;
import com.bookworm.platform.audit.AuditLog;
import com.bookworm.platform.audit.AuditLogRepository;
import com.bookworm.review.domain.model.Review;
import com.bookworm.review.domain.model.ReviewStatus;
import com.bookworm.review.domain.repository.ReviewRepository;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import javax.sql.DataSource;
import org.hibernate.Hibernate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Generated repositories: paging, specifications, derived queries, soft delete, locking, append-only. */
@IntegrationTest
class RepositoryTest {

    @Autowired TestData data;
    @Autowired PlatformTransactionManager txm;
    @Autowired DataSource ds;
    @Autowired ReviewRepository reviews;
    @Autowired CustomerOrderRepository orders;
    @Autowired OrderTotalRepository orderTotals;
    @Autowired BookRepository books;
    @Autowired CategoryRepository categories;
    @Autowired EditionPriceRepository prices;
    @Autowired CartRepository carts;
    @Autowired MemberRepository members;
    @Autowired AuthSessionRepository authSessions;
    @Autowired AuditLogRepository auditLogs;

    TransactionTemplate tx() { return new TransactionTemplate(txm); }
    JdbcTemplate jdbc() { return new JdbcTemplate(ds); }

    // ---------------------------------------------------------------- pagination
    @Test
    void pagesCarryMetadataAndHonourSort() {
        UUID book = UUID.randomUUID();
        for (int rating = 1; rating <= 5; rating++) {
            data.review(book, UUID.randomUUID(), rating, ReviewStatus.PUBLISHED, "r" + rating, "body");
        }
        data.review(book, UUID.randomUUID(), 5, ReviewStatus.REJECTED, "hidden", "body");

        Sort best = Sort.by(Sort.Direction.DESC, "rating");
        Page<Review> p0 = reviews.findByBookIdAndStatus(book, ReviewStatus.PUBLISHED, PageRequest.of(0, 2, best));
        Page<Review> p2 = reviews.findByBookIdAndStatus(book, ReviewStatus.PUBLISHED, PageRequest.of(2, 2, best));

        assertThat(p0.getTotalElements()).isEqualTo(5);
        assertThat(p0.getTotalPages()).isEqualTo(3);
        assertThat(p0.hasNext()).isTrue();
        assertThat(p0.getContent()).extracting(Review::getRating).containsExactly((short) 5, (short) 4);
        assertThat(p2.getContent()).extracting(Review::getRating).containsExactly((short) 1);
        assertThat(p2.hasNext()).isFalse();
        assertThat(reviews.findByBookIdAndStatus(book, ReviewStatus.PUBLISHED)).hasSize(5);   // list variant
    }

    // ---------------------------------------------------------------- derived queries
    @Test
    void derivedUniqueExistsAndListQueries() {
        UUID book = UUID.randomUUID(), member = UUID.randomUUID();
        Review r = data.review(book, member, 4, ReviewStatus.PUBLISHED, "t", "b");

        assertThat(reviews.findByBookIdAndMemberId(book, member)).get().extracting(Review::getId).isEqualTo(r.getId());
        assertThat(reviews.existsByBookIdAndMemberId(book, member)).isTrue();
        assertThat(reviews.existsByBookIdAndMemberId(book, UUID.randomUUID())).isFalse();
        assertThat(reviews.findByMemberId(member)).extracting(Review::getId).containsExactly(r.getId());
        assertThat(reviews.findByMemberId(member, PageRequest.of(0, 5)).getTotalElements()).isEqualTo(1);
        assertThat(reviews.findByCreatedAtBefore(Instant.now().plusSeconds(60), PageRequest.of(0, 1)).getContent()).hasSize(1);
    }

    @Test
    void rootCategoriesAndAssociationIdQueries() {
        Category root = data.category("Root " + TestData.unique(), null);
        Category child = data.category("Child " + TestData.unique(), root);
        Page<Category> roots = categories.findByParentCategoryIsNull(PageRequest.of(0, 1000));
        assertThat(roots.getContent()).extracting(Category::getId).contains(root.getId()).doesNotContain(child.getId());
        assertThat(categories.findBySlug(child.getSlug())).isPresent();
        assertThat(categories.findByParentCategoryIdAndSortOrder(root.getId(), 0)).extracting(Category::getId)
                .containsExactly(child.getId());
    }

    // ---------------------------------------------------------------- specifications
    @Test
    void specificationExecutorPagesCountsAndComposesNullSafeSpecs() {
        UUID book = UUID.randomUUID();
        for (int rating = 1; rating <= 5; rating++) {
            data.review(book, UUID.randomUUID(), rating, ReviewStatus.PUBLISHED, "spec " + rating, "b");
        }
        Specification<Review> spec = Specs.<Review>eq("bookId", book)
                .and(Specs.ge("rating", (short) 3))
                .and(Specs.eq("memberId", null))                     // null = no restriction
                .and(Specs.in("status", List.of()));                 // empty = no restriction

        Page<Review> page = reviews.findAll(spec, PageRequest.of(0, 2, Sort.by("rating")));
        assertThat(page.getTotalElements()).isEqualTo(3);
        assertThat(page.getContent()).extracting(Review::getRating).containsExactly((short) 3, (short) 4);
        assertThat(reviews.count(spec)).isEqualTo(3);
        assertThat(reviews.exists(spec.and(Specs.le("rating", (short) 2)))).isFalse();
        assertThat(reviews.findAll(Specs.<Review>eq("bookId", book), Sort.by(Sort.Direction.DESC, "rating")))
                .extracting(Review::getRating).containsExactly((short) 5, (short) 4, (short) 3, (short) 2, (short) 1);
        assertThat(reviews.findOne(Specs.<Review>eq("bookId", book).and(Specs.eq("rating", (short) 1)))).isPresent();
        assertThat(reviews.findAll(Specs.<Review>anyContainsIgnoreCase("SPEC 1", "title", "body").and(Specs.eq("bookId", book))))
                .hasSize(1);
    }

    // ---------------------------------------------------------------- soft delete
    @Test
    void deletedRowsDisappearFromEveryQueryKind() {
        UUID book = UUID.randomUUID(), member = UUID.randomUUID();
        Review r = data.review(book, member, 2, ReviewStatus.PUBLISHED, "gone", "b");
        reviews.delete(r);

        assertThat(reviews.findById(r.getId())).isEmpty();
        assertThat(reviews.findByBookIdAndMemberId(book, member)).isEmpty();
        assertThat(reviews.existsByBookIdAndMemberId(book, member)).isFalse();
        assertThat(reviews.findByMemberId(member)).isEmpty();
        assertThat(reviews.count(Specs.<Review>eq("bookId", book))).isZero();
        assertThat(jdbc().queryForObject("select is_deleted from review.review where id = ?", Boolean.class, r.getId())).isTrue();
        // the partial unique index lets the member review the book again
        data.review(book, member, 3, ReviewStatus.PUBLISHED, "again", "b");
    }

    // ---------------------------------------------------------------- append-only
    @Test
    void appendOnlyRepositoryInsertsReadsAndCannotDelete() {
        UUID entityId = UUID.randomUUID();
        AuditLog log = new AuditLog();
        log.setSchemaName("ref");
        log.setTableName("currency");
        log.setEntityId(entityId);
        log.setAction(AuditAction.INSERT);
        log.setChangedValues(java.util.Map.of("k", "v"));
        AuditLog saved = auditLogs.save(log);

        assertThat(auditLogs.findById(saved.getId())).isPresent();
        assertThat(auditLogs.findBySchemaNameAndTableNameAndEntityId("ref", "currency", entityId, PageRequest.of(0, 5))
                .getTotalElements()).isEqualTo(1);
        assertThat(AppendOnlyRepository.class.isAssignableFrom(AuditLogRepository.class)).isTrue();
        assertThat(BaseRepository.class.isAssignableFrom(AuditLogRepository.class)).isFalse();
        assertThat(Arrays.stream(AuditLogRepository.class.getMethods()).map(Method::getName))
                .noneMatch(n -> n.startsWith("delete") || n.startsWith("remove"));
    }

    // ---------------------------------------------------------------- views
    @Test
    void viewRepositoryIsReadOnly() {
        CustomerOrder o = data.order(UUID.randomUUID(), UUID.randomUUID(), "ORD-" + TestData.unique(), OrderStatus.CREATED);
        OrderTotal total = orderTotals.findById(o.getId()).orElseThrow();
        assertThat(total.getGrandTotalAmount()).isEqualByComparingTo("399.00");
        assertThat(orderTotals.findAllById(List.of(o.getId()))).hasSize(1);
        assertThat(orderTotals.findAll(PageRequest.of(0, 1)).getContent()).hasSize(1);
        assertThat(Arrays.stream(OrderTotalRepository.class.getMethods()).map(Method::getName))
                .noneMatch(n -> n.startsWith("save") || n.startsWith("delete"));
    }

    // ---------------------------------------------------------------- aggregates
    @Test
    void findWithDetailsLoadsTheWholeAggregateInOneGo() {
        CustomerOrder o = data.order(UUID.randomUUID(), UUID.randomUUID(), "ORD-" + TestData.unique(), OrderStatus.CREATED);
        CustomerOrder loaded = orders.findWithDetailsById(o.getId()).orElseThrow();   // no transaction: must be fully loaded
        assertThat(Hibernate.isInitialized(loaded.getLines())).isTrue();
        assertThat(Hibernate.isInitialized(loaded.getAddresses())).isTrue();
        assertThat(Hibernate.isInitialized(loaded.getDiscounts())).isTrue();
        assertThat(loaded.getLines()).hasSize(1);
        assertThat(orders.findWithDetailsById(UUID.randomUUID())).isEmpty();
    }

    // ---------------------------------------------------------------- prices
    @Test
    void effectivePriceHonoursValidityWindow() {
        Publisher pub = data.publisher();
        Book book = data.book("Priced " + TestData.unique(), BookStatus.PUBLISHED, pub, Instant.now());
        Edition edition = data.edition(book, "PAPERBACK", "en", "300.00");
        EditionPrice current = edition.getPrices().iterator().next();
        current.setValidFrom(Instant.now().minus(10, ChronoUnit.DAYS));
        current.setValidTo(Instant.now().plus(1, ChronoUnit.DAYS));
        books.save(book);
        UUID inr = data.inr();

        assertThat(prices.findEffective(edition.getId(), inr, Instant.now())).extracting(EditionPrice::getAmount)
                .usingRecursiveFieldByFieldElementComparator().containsExactly(new BigDecimal("300.00"));
        assertThat(prices.findEffective(edition.getId(), inr, Instant.now().plus(2, ChronoUnit.DAYS))).isEmpty();
        assertThat(prices.findEffective(edition.getId(), inr, Instant.now().minus(20, ChronoUnit.DAYS))).isEmpty();
        assertThat(prices.findEffectiveForEditions(List.of(edition.getId(), UUID.randomUUID()), inr, Instant.now())).hasSize(1);
    }

    // ---------------------------------------------------------------- carts and sessions
    @Test
    void cartAndSessionLookups() {
        UUID member = UUID.randomUUID();
        Cart cart = new Cart();
        cart.setMemberId(member);
        cart.setStoreId(UUID.randomUUID());
        cart.setCurrencyId(data.inr());
        cart = carts.save(cart);
        assertThat(carts.findFirstByMemberIdAndStatusOrderByLastActivityAtDesc(member, CartStatus.ACTIVE)).isPresent();
        assertThat(carts.findFirstByMemberIdAndStatusOrderByLastActivityAtDesc(member, CartStatus.ABANDONED)).isEmpty();
        assertThat(carts.findByStatusAndLastActivityAtBefore(CartStatus.ACTIVE, Instant.now().plusSeconds(60), PageRequest.of(0, 1000))
                .getContent()).extracting(Cart::getId).contains(cart.getId());

        Member m = new Member();
        m.setEmail("live." + TestData.unique() + "@example.com");
        m.setFirstName("L");
        m = members.save(m);
        Instant now = Instant.now();
        AuthSession live = session(m, now.plusSeconds(600), null);
        session(m, now.minusSeconds(5), null);                    // expired
        session(m, now.plusSeconds(600), now.minusSeconds(1));    // revoked
        assertThat(authSessions.findByMemberIdAndRevokedAtIsNullAndExpiresAtAfter(m.getId(), now))
                .extracting(AuthSession::getId).containsExactly(live.getId());
    }

    private AuthSession session(Member m, Instant expiresAt, Instant revokedAt) {
        AuthSession s = new AuthSession();
        s.setMember(m);
        s.setRefreshTokenHash("h-" + TestData.unique());
        s.setIssuedAt(Instant.now().minus(1, ChronoUnit.HOURS));
        s.setExpiresAt(expiresAt);
        s.setRevokedAt(revokedAt);
        return authSessions.save(s);
    }

    // ---------------------------------------------------------------- pessimistic locking
    @Test
    void lockByIdBlocksASecondWriterUntilTheFirstCommits() throws Exception {
        CustomerOrder o = data.order(UUID.randomUUID(), UUID.randomUUID(), "ORD-" + TestData.unique(), OrderStatus.CREATED);
        Optional<CustomerOrder> found = tx().execute(s -> orders.lockById(o.getId()));
        Optional<CustomerOrder> missing = tx().execute(s -> orders.lockById(UUID.randomUUID()));
        assertThat(found).isPresent();
        assertThat(missing).isEmpty();

        CountDownLatch locked = new CountDownLatch(1), release = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<?> holder = pool.submit(() -> tx().executeWithoutResult(s -> {
                orders.lockById(o.getId());
                locked.countDown();
                await(release);
            }));
            assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();
            Future<?> waiter = pool.submit(() -> tx().executeWithoutResult(s -> orders.lockById(o.getId())));
            assertThatThrownBy(() -> waiter.get(1, TimeUnit.SECONDS)).isInstanceOf(TimeoutException.class);   // still waiting
            release.countDown();
            holder.get(10, TimeUnit.SECONDS);
            waiter.get(10, TimeUnit.SECONDS);                                                                 // proceeds after commit
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(30, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
