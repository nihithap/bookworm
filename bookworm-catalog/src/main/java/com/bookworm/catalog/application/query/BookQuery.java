package com.bookworm.catalog.application.query;

import com.bookworm.catalog.domain.model.BookStatus;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Filters of the book list (BK1) and book search (SR1). Every field is optional.
 *
 * @param text      free text; empty means "no text filter"
 * @param languages ISO codes; only the first is applied (the repository filters by one language)
 * @param formats   format codes (PAPERBACK, HARDCOVER, EBOOK); only the first is applied
 * @param status    honoured for CATALOG_MANAGER only; everyone else sees PUBLISHED books
 * @param sort      API sort token such as {@code price,asc}, {@code title,asc}, {@code publishedAt,desc}, {@code relevance}
 */
public record BookQuery(String text, Set<UUID> categoryIds, UUID authorId, UUID publisherId, List<String> languages,
                        List<String> formats, BigDecimal minPrice, BigDecimal maxPrice, String availability,
                        BookStatus status, String sort) {

    public static BookQuery empty() {
        return new BookQuery(null, null, null, null, null, null, null, null, null, null, null);
    }

    public BookQuery withAuthor(UUID authorId) {
        return new BookQuery(text, categoryIds, authorId, publisherId, languages, formats, minPrice, maxPrice,
                availability, status, sort);
    }

    public BookQuery withSort(String sort) {
        return new BookQuery(text, categoryIds, authorId, publisherId, languages, formats, minPrice, maxPrice,
                availability, status, sort);
    }
}
