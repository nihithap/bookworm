package com.bookworm.catalog.infrastructure.persistence;

import com.bookworm.catalog.domain.model.BookStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Aggregate queries that the generated repositories do not offer (book counts per author, publisher, category). */
@Repository
@Transactional(readOnly = true)
public class CatalogStats {

    @PersistenceContext
    private EntityManager em;

    /** Number of PUBLISHED books per author. Authors without books are absent. */
    public Map<UUID, Long> publishedBooksByAuthor(Collection<UUID> authorIds) {
        return counts("""
                select ba.author.id, count(ba) from BookAuthor ba
                where ba.author.id in :ids and ba.book.status = :st group by ba.author.id""", authorIds, BookStatus.PUBLISHED);
    }

    public Map<UUID, Long> publishedBooksByPublisher(Collection<UUID> publisherIds) {
        return counts("""
                select b.publisher.id, count(b) from Book b
                where b.publisher.id in :ids and b.status = :st group by b.publisher.id""", publisherIds, BookStatus.PUBLISHED);
    }

    public Map<UUID, Long> publishedBooksByCategory(Collection<UUID> categoryIds) {
        return counts("""
                select bc.category.id, count(bc) from BookCategory bc
                where bc.category.id in :ids and bc.book.status = :st group by bc.category.id""", categoryIds, BookStatus.PUBLISHED);
    }

    /** Books of any status linked to the author. Used to block deletes. */
    public boolean authorHasBooks(UUID authorId) {
        return exists("select count(ba) from BookAuthor ba where ba.author.id = :id", authorId);
    }

    public boolean publisherHasBooks(UUID publisherId) {
        return exists("select count(b) from Book b where b.publisher.id = :id", publisherId);
    }

    public boolean categoryHasBooks(UUID categoryId) {
        return exists("select count(bc) from BookCategory bc where bc.category.id = :id", categoryId);
    }

    /** Lowest and highest current price of published books in the currency: {@code [min, max]}, both null when none. */
    public BigDecimal[] priceRange(UUID currencyId, Instant at) {
        Object[] row = em.createQuery("""
                select min(p.amount), max(p.amount) from EditionPrice p
                where p.currency.id = :c and p.validFrom <= :at and (p.validTo is null or p.validTo > :at)
                  and p.edition.book.status = :st""", Object[].class)
                .setParameter("c", currencyId).setParameter("at", at).setParameter("st", BookStatus.PUBLISHED)
                .getSingleResult();
        return new BigDecimal[] {(BigDecimal) row[0], (BigDecimal) row[1]};
    }

    private Map<UUID, Long> counts(String jpql, Collection<UUID> ids, BookStatus status) {
        Map<UUID, Long> out = new HashMap<>();
        if (ids.isEmpty()) {
            return out;
        }
        List<Object[]> rows = em.createQuery(jpql, Object[].class)
                .setParameter("ids", ids).setParameter("st", status).getResultList();
        for (Object[] r : rows) {
            out.put((UUID) r[0], (Long) r[1]);
        }
        return out;
    }

    private boolean exists(String jpql, UUID id) {
        return em.createQuery(jpql, Long.class).setParameter("id", id).getSingleResult() > 0;
    }
}
