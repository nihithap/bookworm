package com.bookworm.catalog.domain.repository;

import com.bookworm.catalog.domain.model.AvailabilityStatus;
import com.bookworm.catalog.domain.model.BookStatus;
import lombok.Builder;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/**
 * Filters for browsing and searching books. Every field is optional; {@code null} means "no filter".
 *
 * @param text            matches title, subtitle, an author's display name (contains, case-insensitive) or an exact ISBN-13
 * @param categoryIds     book is in any of these categories (the caller expands a category to its descendants)
 * @param authorId        book is written by this author
 * @param publisherId     book is from this publisher
 * @param salesCatalogIds book is listed in any of these sales catalogs (browse by entitlement)
 * @param formatCode      some edition has this format, for example {@code PAPERBACK}
 * @param languageCode    some edition has this language ISO code, for example {@code en}
 * @param availability    some edition has this availability
 * @param currencyId      currency used for the price filter and price sort
 * @param minPrice        some matching edition costs at least this much (inclusive)
 * @param maxPrice        some matching edition costs at most this much (inclusive)
 * @param priceAt         instant at which a price must be valid; defaults to now
 * @param status          book lifecycle status; storefront callers pass {@link BookStatus#PUBLISHED}
 * @param sort            ordering when the {@code Pageable} carries no sort
 *
 * <p>All edition filters (format, language, availability, price) must be satisfied by the <em>same</em>
 * edition: "paperback in Hindi under 300" does not match a Hindi eBook plus an English paperback.
 */
@Builder(toBuilder = true)
public record BookSearchCriteria(
        String text,
        Set<UUID> categoryIds,
        UUID authorId,
        UUID publisherId,
        Set<UUID> salesCatalogIds,
        String formatCode,
        String languageCode,
        AvailabilityStatus availability,
        UUID currencyId,
        BigDecimal minPrice,
        BigDecimal maxPrice,
        Instant priceAt,
        BookStatus status,
        BookSort sort) {

    public BookSearchCriteria {
        if ((minPrice != null || maxPrice != null) && currencyId == null) {
            throw new IllegalArgumentException("currencyId is required when a price range is given");
        }
        if (minPrice != null && maxPrice != null && minPrice.compareTo(maxPrice) > 0) {
            throw new IllegalArgumentException("minPrice must not exceed maxPrice");
        }
    }

    /** Published books, newest first, no other filter. */
    public static BookSearchCriteria published() {
        return BookSearchCriteria.builder().status(BookStatus.PUBLISHED).sort(BookSort.NEWEST).build();
    }
}
