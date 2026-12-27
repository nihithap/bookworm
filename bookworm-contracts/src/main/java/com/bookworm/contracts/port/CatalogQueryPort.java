package com.bookworm.contracts.port;

import com.bookworm.api.model.AuthorResponse;
import com.bookworm.api.model.BookMini;
import com.bookworm.api.model.BookSummary;
import com.bookworm.api.model.EditionSummary;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Read access to the catalog for the cart, wishlist, ordering, fulfilment, review and promotion modules. */
public interface CatalogQueryPort {

    /**
     * Purchase facts about one edition at the moment of the call.
     *
     * @param purchasable book is PUBLISHED, edition is not deleted, availability is IN_STOCK or PRE_ORDER
     *                    and a price exists in the requested currency
     * @param priceAmount current price in the requested currency, null when none exists
     */
    record EditionView(UUID editionId, UUID bookId, String bookTitle, String isbn13, String formatCode,
                       boolean digital, String availability, boolean purchasable,
                       BigDecimal priceAmount, Integer weightGrams) {
    }

    Map<UUID, EditionView> editions(Collection<UUID> editionIds, UUID currencyId);

    /** Cheapest purchasable edition of the book, or empty. */
    Optional<EditionView> defaultEdition(UUID bookId, UUID currencyId);

    /** Ids of PUBLISHED books among the given ids. */
    Set<UUID> visibleBookIds(Collection<UUID> bookIds);

    /** Book id of an edition, regardless of purchasability. Empty for unknown or deleted editions. */
    Map<UUID, UUID> bookIdsOfEditions(Collection<UUID> editionIds);

    /** For each book: its category ids plus the ids of every ancestor category. */
    Map<UUID, Set<UUID>> categoryIdsWithAncestors(Collection<UUID> bookIds);

    // ---- ready-made response fragments ----

    Map<UUID, BookMini> bookMinis(Collection<UUID> bookIds);

    Map<UUID, EditionSummary> editionSummaries(Collection<UUID> editionIds, UUID currencyId);

    /** Full summary cards. {@code memberId} may be null; then {@code wishlisted} is false. */
    Map<UUID, BookSummary> bookSummaries(Collection<UUID> bookIds, UUID currencyId, UUID memberId);

    /** Authors that exist, with counts. {@code memberId} may be null. Unknown ids are absent from the map. */
    Map<UUID, AuthorResponse> authors(Collection<UUID> authorIds, UUID memberId);

    /** Newest PUBLISHED books of the author. */
    List<BookSummary> latestBooksOfAuthor(UUID authorId, int limit, UUID currencyId, UUID memberId);
}
