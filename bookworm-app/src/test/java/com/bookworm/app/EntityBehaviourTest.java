package com.bookworm.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bookworm.cart.domain.model.Cart;
import com.bookworm.cart.domain.model.CartItem;
import com.bookworm.catalog.domain.model.Book;
import com.bookworm.catalog.domain.model.BookFormat;
import com.bookworm.catalog.domain.model.Currency;
import com.bookworm.catalog.domain.model.Edition;
import com.bookworm.catalog.domain.model.EditionPrice;
import com.bookworm.catalog.domain.model.Language;
import com.bookworm.catalog.domain.model.Publisher;
import com.bookworm.engagement.domain.model.Wishlist;
import com.bookworm.identity.domain.model.Address;
import com.bookworm.identity.domain.model.AuthSession;
import com.bookworm.identity.domain.model.Member;
import com.bookworm.identity.domain.model.MemberStatus;
import com.bookworm.ordering.domain.model.CheckoutSession;
import com.bookworm.ordering.domain.model.CustomerOrder;
import com.bookworm.ordering.domain.model.FulfilmentType;
import com.bookworm.ordering.domain.model.OrderLine;
import com.bookworm.ordering.domain.model.OrderStatus;
import com.bookworm.ordering.domain.model.OrderTotal;
import com.bookworm.platform.audit.AuditAction;
import com.bookworm.platform.audit.AuditLog;
import com.bookworm.review.domain.model.BookRatingSummary;
import jakarta.persistence.EntityManager;
import jakarta.persistence.OptimisticLockException;
import jakarta.persistence.PersistenceContext;
import java.math.BigDecimal;
import java.net.InetAddress;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Throwaway behaviour checks for the generated entities against a real PostgreSQL 16. */
@IntegrationTest
class EntityBehaviourTest {

    @PersistenceContext EntityManager em;
    @Autowired PlatformTransactionManager txm;
    @Autowired DataSource ds;

    TransactionTemplate tx() { return new TransactionTemplate(txm); }
    JdbcTemplate jdbc() { return new JdbcTemplate(ds); }

    static String unique() { return UUID.randomUUID().toString().substring(0, 8); }

    @AfterEach
    void clearActor() { Actor.clear(); }

    // ---------------------------------------------------------------- auditing + optimistic locking
    @Test
    void auditingAndVersioning() {
        Actor.act(Actor.DEFAULT);
        UUID id = tx().execute(s -> {
            Member m = new Member();
            m.setEmail("Audit." + unique() + "@Example.com");
            m.setFirstName("Ada");
            em.persist(m);
            em.flush();
            assertThat(m.getId()).isNotNull();                       // UUID generated in the application
            assertThat(m.getCreatedBy()).isEqualTo(Actor.DEFAULT);
            assertThat(m.getUpdatedBy()).isEqualTo(Actor.DEFAULT);
            assertThat(m.getCreatedAt()).isNotNull();
            assertThat(m.getUpdatedAt()).isNotNull();
            assertThat(m.getVersion()).isEqualTo(0L);
            assertThat(m.getStatus()).isEqualTo(MemberStatus.REGISTERED);  // DB default mirrored in Java
            assertThat(m.isDeleted()).isFalse();
            return m.getId();
        });
        assertThat(jdbc().queryForObject("select version from identity.member where id = ?", Long.class, id)).isEqualTo(0L);

        Actor.act(UUID.fromString("22222222-2222-2222-2222-222222222222"));
        tx().executeWithoutResult(s -> {
            Member m = em.find(Member.class, id);
            m.setLastName("Lovelace");
        });
        // Hibernate bumped to 1, the DB trigger also sets old+1 => exactly 1 (no double increment)
        assertThat(jdbc().queryForObject("select version from identity.member where id = ?", Long.class, id)).isEqualTo(1L);
        Map<String, Object> row = jdbc().queryForMap("select created_by, updated_by from identity.member where id = ?", id);
        assertThat(row.get("created_by")).isEqualTo(Actor.DEFAULT);                                  // immutable
        assertThat(row.get("updated_by")).isEqualTo(UUID.fromString("22222222-2222-2222-2222-222222222222"));

        tx().executeWithoutResult(s -> em.find(Member.class, id).setFirstName("Augusta"));
        assertThat(jdbc().queryForObject("select version from identity.member where id = ?", Long.class, id)).isEqualTo(2L);
    }

    @Test
    void staleUpdateIsRejected() {
        Actor.act(Actor.DEFAULT);
        UUID id = tx().execute(s -> {
            Member m = new Member();
            m.setEmail("lock." + unique() + "@example.com");
            m.setFirstName("L");
            em.persist(m);
            return m.getId();
        });
        Member stale = tx().execute(s -> {
            Member m = em.find(Member.class, id);
            em.detach(m);
            return m;
        });
        tx().executeWithoutResult(s -> em.find(Member.class, id).setFirstName("winner"));
        stale.setFirstName("loser");
        assertThatThrownBy(() -> tx().executeWithoutResult(s -> em.merge(stale)))
                .isInstanceOfAny(OptimisticLockException.class, OptimisticLockingFailureException.class);
        assertThat(jdbc().queryForObject("select first_name from identity.member where id = ?", String.class, id)).isEqualTo("winner");
    }

    // ---------------------------------------------------------------- soft delete
    @Test
    void softDeleteHidesRowAndFreesUniqueKey() {
        UUID memberId = UUID.randomUUID();
        UUID id = tx().execute(s -> {
            Wishlist w = new Wishlist();
            w.setMemberId(memberId);
            em.persist(w);
            return w.getId();
        });
        tx().executeWithoutResult(s -> em.remove(em.find(Wishlist.class, id)));
        Map<String, Object> row = jdbc().queryForMap("select is_deleted, version from engagement.wishlist where id = ?", id);
        assertThat(row.get("is_deleted")).isEqualTo(true);                 // row kept, flagged
        assertThat(row.get("version")).isEqualTo(1L);
        Wishlist gone = tx().execute(s -> em.find(Wishlist.class, id));
        assertThat(gone).isNull();                                          // @SQLRestriction hides it
        // partial unique index (WHERE NOT is_deleted) lets the same member get a new wishlist
        tx().executeWithoutResult(s -> {
            Wishlist w = new Wishlist();
            w.setMemberId(memberId);
            em.persist(w);
        });
    }

    // ---------------------------------------------------------------- relationships + cascade
    @Test
    void catalogAggregateCascadesAndOrphansAreRemoved() {
        UUID bookId = tx().execute(s -> {
            Currency inr = em.createQuery("select c from Currency c where c.code = 'INR'", Currency.class).getSingleResult();
            BookFormat fmt = em.createQuery("select f from BookFormat f where f.code = 'PAPERBACK'", BookFormat.class).getSingleResult();
            Language en = em.createQuery("select l from Language l where l.isoCode = 'en'", Language.class).getSingleResult();
            Publisher p = new Publisher();
            p.setName("Pub " + unique());
            p.setSlug("pub-" + unique());
            em.persist(p);
            Book b = new Book();
            b.setTitle("Cascade");
            b.setSlug("cascade-" + unique());
            b.setPublisher(p);
            Edition e = new Edition();
            e.setFormat(fmt);
            e.setLanguage(en);
            e.setIsbn13(String.valueOf(9_780_000_000_000L + (long) (Math.random() * 1_000_000_000L)));
            e.setWeightGrams(300);
            EditionPrice price = new EditionPrice();
            price.setCurrency(inr);
            price.setAmount(new BigDecimal("399.00"));
            e.addEditionPrice(price);
            b.addEdition(e);
            em.persist(b);                              // cascades to edition and price
            return b.getId();
        });
        tx().executeWithoutResult(s -> {
            Book b = em.find(Book.class, bookId);
            assertThat(b.getEditions()).hasSize(1);
            Edition e = b.getEditions().iterator().next();
            assertThat(e.getPrices()).hasSize(1);
            assertThat(e.getPrices().iterator().next().getCurrency().getCode()).isEqualTo("INR");
            e.getPrices().iterator().next().setAmount(new BigDecimal("449.00"));
        });
        tx().executeWithoutResult(s -> {
            Book b = em.find(Book.class, bookId);
            Edition e = b.getEditions().iterator().next();
            e.removeEditionPrice(e.getPrices().iterator().next());     // orphan removal => soft delete
        });
        assertThat(jdbc().queryForObject(
                "select count(*) from catalog.edition_price p join catalog.edition e on e.id=p.edition_id where e.book_id=? and not p.is_deleted",
                Long.class, bookId)).isEqualTo(0L);
        assertThat(jdbc().queryForObject(
                "select count(*) from catalog.edition_price p join catalog.edition e on e.id=p.edition_id where e.book_id=? and p.is_deleted",
                Long.class, bookId)).isEqualTo(1L);
    }

    // ---------------------------------------------------------------- ordering graph, views, HQL
    @Test
    void orderGraphViewAndQueries() {
        UUID memberId = UUID.randomUUID(), storeId = UUID.randomUUID(), editionId = UUID.randomUUID(), bookId = UUID.randomUUID();
        UUID currencyId = jdbc().queryForObject("select id from ref.currency where code='INR'", UUID.class);
        UUID orderId = tx().execute(s -> {
            Cart cart = new Cart();
            cart.setMemberId(memberId);
            cart.setStoreId(storeId);
            cart.setCurrencyId(currencyId);
            CartItem item = new CartItem();
            item.setEditionId(editionId);
            item.setQuantity(2);
            item.setUnitPriceAmount(new BigDecimal("399.00"));
            cart.addCartItem(item);
            em.persist(cart);

            CheckoutSession cs = new CheckoutSession();
            cs.setCartId(cart.getId());
            cs.setMemberId(memberId);
            cs.setStoreId(storeId);
            cs.setCurrencyId(currencyId);
            cs.setExpiresAt(Instant.now().plusSeconds(3600));
            em.persist(cs);

            CustomerOrder o = new CustomerOrder();
            o.setOrderNumber("ORD-" + unique());
            o.setMemberId(memberId);
            o.setStoreId(storeId);
            o.setCheckoutSession(cs);
            o.setCurrencyId(currencyId);
            o.setShippingAmount(new BigDecimal("40.00"));
            for (short n = 2; n >= 1; n--) {                 // inserted out of order on purpose
                OrderLine l = new OrderLine();
                l.setLineNumber(n);
                l.setEditionId(UUID.randomUUID());
                l.setBookId(bookId);
                l.setTitleSnapshot("T" + n);
                l.setIsbn13Snapshot("9780000000002");
                l.setFulfilmentType(FulfilmentType.PHYSICAL);
                l.setQuantity(1);
                l.setUnitPriceAmount(new BigDecimal("399.00"));
                o.addOrderLine(l);
            }
            em.persist(o);
            return o.getId();
        });
        tx().executeWithoutResult(s -> {
            CustomerOrder o = em.find(CustomerOrder.class, orderId);
            assertThat(o.getStatus()).isEqualTo(OrderStatus.CREATED);
            assertThat(o.getLines()).extracting(OrderLine::getLineNumber).containsExactly((short) 1, (short) 2); // @OrderBy
            assertThat(o.getCheckoutSession().getCartId()).isNotNull();                                        // lazy ManyToOne
            List<OrderLine> lines = em.createQuery(
                    "select l from OrderLine l where l.customerOrder.id = :id order by l.lineNumber", OrderLine.class)
                    .setParameter("id", orderId).getResultList();
            assertThat(lines).hasSize(2);
            OrderTotal total = em.find(OrderTotal.class, orderId);                 // view entity
            assertThat(total.getGrandTotalAmount()).isEqualByComparingTo("838.00"); // 2*399 + 40
        });
        assertThat(jdbc().queryForObject("select status from ordering.customer_order where id=?", String.class, orderId)).isEqualTo("CREATED");
    }

    @Test
    void materializedViewEntityReadsRatings() {
        UUID bookId = UUID.randomUUID();
        jdbc().update("insert into review.review(book_id,member_id,order_id,rating,status) values (?,?,?,5,'PUBLISHED')",
                bookId, UUID.randomUUID(), UUID.randomUUID());
        jdbc().execute("refresh materialized view review.mv_book_rating_summary");
        BookRatingSummary s = tx().execute(t -> em.find(BookRatingSummary.class, bookId));
        assertThat(s).isNotNull();
        assertThat(s.getRatingCount()).isEqualTo(1L);
        assertThat(s.getRating5Count()).isEqualTo(1L);
    }

    @Test
    void membersAddressHqlOnKeywordNamedProperty() {
        Actor.act(Actor.DEFAULT);
        UUID memberId = tx().execute(s -> {
            Member m = new Member();
            m.setEmail("addr." + unique() + "@example.com");
            m.setFirstName("A");
            em.persist(m);
            AuthSession session = new AuthSession();
            session.setMember(m);
            session.setRefreshTokenHash("h-" + unique());
            session.setExpiresAt(Instant.now().plusSeconds(60));
            try { session.setIpAddress(InetAddress.getByName("203.0.113.9")); } catch (Exception e) { throw new RuntimeException(e); }
            em.persist(session);
            return m.getId();
        });
        tx().executeWithoutResult(s -> {
            List<AuthSession> list = em.createQuery("select a from AuthSession a where a.member.id = :id", AuthSession.class)
                    .setParameter("id", memberId).getResultList();
            assertThat(list).hasSize(1);
            assertThat(list.get(0).getIpAddress().getHostAddress()).isEqualTo("203.0.113.9");   // inet
            List<Address> none = em.createQuery("select a from Address a where a.member.id = :id", Address.class)
                    .setParameter("id", memberId).getResultList();
            assertThat(none).isEmpty();
        });
    }

    // ---------------------------------------------------------------- append-only
    @Test
    void appendOnlyEntityInsertsAndIgnoresUpdates() {
        Actor.act(Actor.DEFAULT);
        UUID id = tx().execute(s -> {
            AuditLog a = new AuditLog();
            a.setSchemaName("ref");
            a.setTableName("currency");
            a.setEntityId(UUID.randomUUID());
            a.setAction(AuditAction.INSERT);
            a.setChangedValues(Map.of("name", "Rupee", "minor", 2));
            em.persist(a);
            return a.getId();
        });
        tx().executeWithoutResult(s -> {
            AuditLog a = em.find(AuditLog.class, id);
            assertThat(a.getCreatedBy()).isEqualTo(Actor.DEFAULT);
            assertThat(a.getChangedValues()).containsEntry("name", "Rupee");           // jsonb
            a.setSchemaName("changed");   // @Immutable: Hibernate must not issue an UPDATE (the DB would reject it)
        });
        assertThat(jdbc().queryForObject("select schema_name from platform.audit_log where id=?", String.class, id)).isEqualTo("ref");
    }
}
