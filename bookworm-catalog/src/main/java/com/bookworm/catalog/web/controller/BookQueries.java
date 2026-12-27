package com.bookworm.catalog.web.controller;

import com.bookworm.catalog.application.query.BookQuery;
import com.bookworm.catalog.domain.model.BookStatus;
import java.math.BigDecimal;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;

/** Builds the {@link BookQuery} of the book list, the book search and the author and publisher book lists. */
final class BookQueries {

    private BookQueries() {
    }

    static BookQuery of(String text, List<UUID> categoryIds, UUID authorId, UUID publisherId, List<String> languages,
                        List<String> formats, BigDecimal minPrice, BigDecimal maxPrice, String availability,
                        com.bookworm.api.model.BookStatus status, String sort) {
        return new BookQuery(text, categoryIds == null ? null : new LinkedHashSet<>(categoryIds), authorId,
                publisherId, languages, formats, minPrice, maxPrice, availability,
                status == null ? null : BookStatus.valueOf(status.name()), sort);
    }

    static BookQuery forAuthor(UUID authorId, String sort) {
        return BookQuery.empty().withAuthor(authorId).withSort(sort);
    }

    static BookQuery forPublisher(UUID publisherId, String sort) {
        return new BookQuery(null, null, null, publisherId, null, null, null, null, null, null, sort);
    }
}
