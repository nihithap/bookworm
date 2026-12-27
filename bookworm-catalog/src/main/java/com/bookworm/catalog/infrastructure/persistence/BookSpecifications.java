package com.bookworm.catalog.infrastructure.persistence;

import com.bookworm.catalog.domain.model.Book;
import com.bookworm.catalog.domain.model.BookAuthor;
import com.bookworm.catalog.domain.model.BookCategory;
import com.bookworm.catalog.domain.model.Edition;
import com.bookworm.catalog.domain.model.EditionPrice;
import com.bookworm.catalog.domain.model.SalesCatalogBook;
import com.bookworm.catalog.domain.repository.BookSearchCriteria;
import com.bookworm.catalog.domain.repository.BookSort;
import com.bookworm.common.persistence.Specs;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import org.springframework.data.jpa.domain.Specification;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Specifications for {@link Book}. Every one-to-many condition uses {@code EXISTS}, so a book appears
 * once and paging counts are exact (no {@code DISTINCT}, no row multiplication).
 */
public final class BookSpecifications {

    private BookSpecifications() {
    }

    public static Specification<Book> matching(BookSearchCriteria c) {
        return Specs.<Book>eq("status", c.status())
                .and(Specs.eq("publisher.id", c.publisherId()))
                .and(textMatches(c.text()))
                .and(inAnyCategory(c.categoryIds()))
                .and(writtenBy(c.authorId()))
                .and(listedInAnySalesCatalog(c.salesCatalogIds()))
                .and(hasMatchingEdition(c))
                .and(orderedBy(c));
    }

    /** Title or subtitle contains the text, an author's display name contains it, or an edition has that ISBN-13. */
    public static Specification<Book> textMatches(String text) {
        if (text == null || text.isBlank()) {
            return Specs.all();
        }
        String term = text.trim();
        return (root, query, cb) -> {
            Subquery<Integer> byAuthor = query.subquery(Integer.class);
            Root<BookAuthor> ba = byAuthor.from(BookAuthor.class);
            byAuthor.select(cb.literal(1)).where(
                    cb.equal(ba.get("book"), root),
                    Specs.ilike(cb, ba.get("author").<String>get("displayName"), term));

            Subquery<Integer> byIsbn = query.subquery(Integer.class);
            Root<Edition> e = byIsbn.from(Edition.class);
            byIsbn.select(cb.literal(1)).where(cb.equal(e.get("book"), root), cb.equal(e.get("isbn13"), term));

            return cb.or(
                    Specs.ilike(cb, root.<String>get("title"), term),
                    Specs.ilike(cb, root.<String>get("subtitle"), term),
                    cb.exists(byAuthor),
                    cb.exists(byIsbn));
        };
    }

    public static Specification<Book> inAnyCategory(Set<UUID> categoryIds) {
        if (categoryIds == null || categoryIds.isEmpty()) {
            return Specs.all();
        }
        return (root, query, cb) -> {
            Subquery<Integer> sq = query.subquery(Integer.class);
            Root<BookCategory> bc = sq.from(BookCategory.class);
            sq.select(cb.literal(1)).where(cb.equal(bc.get("book"), root), bc.get("category").get("id").in(categoryIds));
            return cb.exists(sq);
        };
    }

    public static Specification<Book> writtenBy(UUID authorId) {
        if (authorId == null) {
            return Specs.all();
        }
        return (root, query, cb) -> {
            Subquery<Integer> sq = query.subquery(Integer.class);
            Root<BookAuthor> ba = sq.from(BookAuthor.class);
            sq.select(cb.literal(1)).where(cb.equal(ba.get("book"), root), cb.equal(ba.get("author").get("id"), authorId));
            return cb.exists(sq);
        };
    }

    public static Specification<Book> listedInAnySalesCatalog(Set<UUID> salesCatalogIds) {
        if (salesCatalogIds == null || salesCatalogIds.isEmpty()) {
            return Specs.all();
        }
        return (root, query, cb) -> {
            Subquery<Integer> sq = query.subquery(Integer.class);
            Root<SalesCatalogBook> scb = sq.from(SalesCatalogBook.class);
            sq.select(cb.literal(1)).where(cb.equal(scb.get("book"), root), scb.get("salesCatalogId").in(salesCatalogIds));
            return cb.exists(sq);
        };
    }

    /** One edition satisfies every given edition filter: format, language, availability and price. */
    public static Specification<Book> hasMatchingEdition(BookSearchCriteria c) {
        boolean priced = c.minPrice() != null || c.maxPrice() != null;
        if (c.formatCode() == null && c.languageCode() == null && c.availability() == null && !priced) {
            return Specs.all();
        }
        Instant at = c.priceAt() != null ? c.priceAt() : Instant.now();
        return (root, query, cb) -> {
            Subquery<Integer> sq = query.subquery(Integer.class);
            Root<Edition> e = sq.from(Edition.class);
            List<Predicate> where = new ArrayList<>();
            where.add(cb.equal(e.get("book"), root));
            if (c.formatCode() != null) {
                where.add(cb.equal(e.get("format").get("code"), c.formatCode()));
            }
            if (c.languageCode() != null) {
                where.add(cb.equal(e.get("language").get("isoCode"), c.languageCode()));
            }
            if (c.availability() != null) {
                where.add(cb.equal(e.get("availabilityStatus"), c.availability()));
            }
            if (priced) {
                Subquery<Integer> ps = sq.subquery(Integer.class);
                Root<EditionPrice> p = ps.from(EditionPrice.class);
                List<Predicate> price = new ArrayList<>();
                price.add(cb.equal(p.get("edition"), e));
                price.add(cb.equal(p.get("currency").get("id"), c.currencyId()));
                price.add(cb.lessThanOrEqualTo(p.<Instant>get("validFrom"), at));
                price.add(cb.or(cb.isNull(p.get("validTo")), cb.greaterThan(p.<Instant>get("validTo"), at)));
                if (c.minPrice() != null) {
                    price.add(cb.greaterThanOrEqualTo(p.<BigDecimal>get("amount"), c.minPrice()));
                }
                if (c.maxPrice() != null) {
                    price.add(cb.lessThanOrEqualTo(p.<BigDecimal>get("amount"), c.maxPrice()));
                }
                ps.select(cb.literal(1)).where(price.toArray(Predicate[]::new));
                where.add(cb.exists(ps));
            }
            sq.select(cb.literal(1)).where(where.toArray(Predicate[]::new));
            return cb.exists(sq);
        };
    }

    /**
     * Applies the criteria's sort. It is a no-op for the count query and when the caller's {@code Pageable}
     * has a sort (Spring Data then replaces the order by).
     */
    public static Specification<Book> orderedBy(BookSearchCriteria c) {
        BookSort sort = c.sort() == null ? BookSort.RELEVANCE : c.sort();
        Instant at = c.priceAt() != null ? c.priceAt() : Instant.now();
        return (root, query, cb) -> {
            if (query.getResultType() == Long.class || query.getResultType() == long.class) {
                return null;
            }
            boolean byPrice = (sort == BookSort.PRICE_LOW_HIGH || sort == BookSort.PRICE_HIGH_LOW) && c.currencyId() != null;
            if (byPrice) {
                Subquery<BigDecimal> lowest = query.subquery(BigDecimal.class);
                Root<EditionPrice> p = lowest.from(EditionPrice.class);
                lowest.select(cb.min(p.<BigDecimal>get("amount"))).where(
                        cb.equal(p.get("edition").get("book"), root),
                        cb.equal(p.get("currency").get("id"), c.currencyId()),
                        cb.lessThanOrEqualTo(p.<Instant>get("validFrom"), at),
                        cb.or(cb.isNull(p.get("validTo")), cb.greaterThan(p.<Instant>get("validTo"), at)));
                query.orderBy(sort == BookSort.PRICE_LOW_HIGH ? cb.asc(lowest) : cb.desc(lowest), cb.asc(root.get("title")));
            } else if (sort == BookSort.TITLE) {
                query.orderBy(cb.asc(root.get("title")));
            } else {
                query.orderBy(cb.desc(root.get("publishedAt")), cb.desc(root.get("createdAt")));
            }
            return null;
        };
    }
}
