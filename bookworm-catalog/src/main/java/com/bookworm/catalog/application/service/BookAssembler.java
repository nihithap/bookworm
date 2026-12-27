package com.bookworm.catalog.application.service;

import com.bookworm.api.mapping.CommonMappings;
import com.bookworm.api.model.AuthorRef;
import com.bookworm.api.model.BookDetailResponse;
import com.bookworm.api.model.BookFormat;
import com.bookworm.api.model.BookMini;
import com.bookworm.api.model.BookSummary;
import com.bookworm.api.model.CategoryRef;
import com.bookworm.api.model.DeliveryEstimate;
import com.bookworm.api.model.EditionResponse;
import com.bookworm.api.model.EditionSummary;
import com.bookworm.api.model.Money;
import com.bookworm.api.model.RatingSummary;
import com.bookworm.catalog.domain.model.AvailabilityStatus;
import com.bookworm.catalog.domain.model.Book;
import com.bookworm.catalog.domain.model.BookAuthor;
import com.bookworm.catalog.domain.model.BookCategory;
import com.bookworm.catalog.domain.model.BookStatus;
import com.bookworm.catalog.domain.model.Edition;
import com.bookworm.catalog.domain.model.EditionPrice;
import com.bookworm.catalog.domain.repository.EditionPriceRepository;
import com.bookworm.catalog.infrastructure.persistence.CurrencyCodeResolver;
import com.bookworm.catalog.web.mapper.AuthorMapper;
import com.bookworm.catalog.web.mapper.BookMapper;
import com.bookworm.catalog.web.mapper.CategoryMapper;
import com.bookworm.catalog.web.mapper.EditionMapper;
import com.bookworm.contracts.port.EngagementPorts.RatingQueryPort;
import com.bookworm.contracts.port.EngagementPorts.RatingView;
import com.bookworm.contracts.port.EngagementPorts.WishlistQueryPort;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Builds book, edition and price fragments of the API from entities. It batches the price, rating and
 * wishlist lookups so that a page of books costs a constant number of extra queries, and it fills the
 * response components that the stage-10 mappers leave to the service (authors, genres, default edition,
 * formats, rating, wishlisted, current price).
 *
 * <p>Call it inside a transaction: it walks lazy associations.
 */
@Component
@RequiredArgsConstructor
public class BookAssembler {

    private static final int SHORT_DESCRIPTION_LENGTH = 160;

    private final EditionPriceRepository prices;
    private final BookMapper bookMapper;
    private final EditionMapper editionMapper;
    private final AuthorMapper authorMapper;
    private final CategoryMapper categoryMapper;
    private final CurrencyCodeResolver currencyCodes;
    private final RatingQueryPort ratings;
    private final WishlistQueryPort wishlist;

    // ------------------------------------------------------------------ rules shared with the query port

    /** An edition can be bought when its book is PUBLISHED, it is in stock or pre-orderable, and it has a price. */
    public static boolean isSellable(Edition e, EditionPrice price) {
        AvailabilityStatus a = e.getAvailabilityStatus();
        return price != null && e.getBook().getStatus() == BookStatus.PUBLISHED
                && (a == AvailabilityStatus.IN_STOCK || a == AvailabilityStatus.PRE_ORDER);
    }

    /** Effective price of each edition in the currency, keyed by edition id. */
    public Map<UUID, EditionPrice> currentPrices(Collection<Edition> editions, UUID currencyId) {
        Map<UUID, EditionPrice> out = new HashMap<>();
        if (editions.isEmpty()) {
            return out;
        }
        List<UUID> ids = editions.stream().map(Edition::getId).toList();
        for (EditionPrice p : prices.findEffectiveForEditions(ids, currencyId, Instant.now())) {
            out.putIfAbsent(p.getEdition().getId(), p); // rows come newest first
        }
        return out;
    }

    /** Cheapest sellable edition, else the cheapest priced one, else the first. */
    public Optional<Edition> defaultEdition(Collection<Edition> editions, Map<UUID, EditionPrice> priceById) {
        Comparator<Edition> byPrice = Comparator.comparing(e -> priceById.get(e.getId()).getAmount());
        return editions.stream().filter(e -> isSellable(e, priceById.get(e.getId()))).min(byPrice)
                .or(() -> editions.stream().filter(e -> priceById.get(e.getId()) != null).min(byPrice))
                .or(() -> editions.stream().findFirst());
    }

    // ------------------------------------------------------------------ editions

    public EditionSummary editionSummary(Edition e, EditionPrice price, UUID currencyId) {
        EditionSummary base = editionMapper.toEditionSummary(e);
        return new EditionSummary(base.id(), formatOf(e), e.getLanguage().getIsoCode(), money(price, currencyId),
                base.availabilityStatus(), deliveryEstimate(e));
    }

    public Map<UUID, EditionSummary> editionSummaries(Collection<Edition> editions, UUID currencyId) {
        Map<UUID, EditionPrice> priceById = currentPrices(editions, currencyId);
        Map<UUID, EditionSummary> out = new LinkedHashMap<>();
        for (Edition e : editions) {
            out.put(e.getId(), editionSummary(e, priceById.get(e.getId()), currencyId));
        }
        return out;
    }

    public EditionResponse editionResponse(Edition e, EditionPrice price, UUID currencyId) {
        EditionResponse base = editionMapper.toEditionResponse(e);
        return new EditionResponse(base.id(), base.bookId(), formatOf(e), e.getLanguage().getIsoCode(), base.isbn13(),
                base.pageCount(), base.weightGrams(), base.publicationDate(), base.availabilityStatus(),
                money(price, currencyId), deliveryEstimate(e), base.version());
    }

    public List<EditionResponse> editionResponses(Collection<Edition> editions, UUID currencyId) {
        Map<UUID, EditionPrice> priceById = currentPrices(editions, currencyId);
        return editions.stream().map(e -> editionResponse(e, priceById.get(e.getId()), currencyId)).toList();
    }

    // ------------------------------------------------------------------ books

    /** Summaries in the order of {@code books}. {@code memberId} may be null. */
    public List<BookSummary> summaries(List<Book> books, UUID currencyId, UUID memberId) {
        Context ctx = context(books, currencyId, memberId);
        return books.stream().map(b -> summary(b, ctx, currencyId)).toList();
    }

    public BookSummary summary(Book book, UUID currencyId, UUID memberId) {
        return summaries(List.of(book), currencyId, memberId).get(0);
    }

    public BookDetailResponse detail(Book book, UUID currencyId, UUID memberId) {
        Context ctx = context(List.of(book), currencyId, memberId);
        BookSummary s = summary(book, ctx, currencyId);
        BookDetailResponse base = bookMapper.toBookDetailResponse(book);
        List<Edition> editions = sortedEditions(book);
        List<EditionResponse> editionDtos = editions.stream()
                .map(e -> editionResponse(e, ctx.prices.get(e.getId()), currencyId)).toList();
        CategoryRef primary = book.getBookCategories().stream().filter(BookCategory::isPrimary).findFirst()
                .map(bc -> categoryMapper.toCategoryRef(bc.getCategory())).orElse(null);
        Map<String, Object> counts = new LinkedHashMap<>();
        counts.put("editions", editions.size());
        counts.put("authors", book.getBookAuthors().size());
        counts.put("categories", book.getBookCategories().size());
        return new BookDetailResponse(base.id(), base.title(), base.slug(), base.coverImageUrl(), s.shortDescription(),
                s.authors(), s.publisher(), s.genres(), s.defaultEdition(), s.formats(), s.rating(), s.wishlisted(),
                base.subtitle(), base.description(), primary, editionDtos, base.status(), base.publishedAt(), counts,
                base.version(), base.createdAt(), base.updatedAt());
    }

    public Map<UUID, BookMini> minis(Collection<Book> books) {
        Map<UUID, BookMini> out = new LinkedHashMap<>();
        for (Book b : books) {
            BookMini base = bookMapper.toBookMini(b);
            out.put(b.getId(), new BookMini(base.id(), base.title(), base.coverImageUrl(), authorRefs(b)));
        }
        return out;
    }

    // ------------------------------------------------------------------ internals

    private record Context(Map<UUID, EditionPrice> prices, Map<UUID, RatingView> ratings, Set<UUID> wishlisted) {
    }

    private Context context(List<Book> books, UUID currencyId, UUID memberId) {
        List<Edition> editions = books.stream().flatMap(b -> b.getEditions().stream()).toList();
        List<UUID> bookIds = books.stream().map(Book::getId).toList();
        Set<UUID> wished = memberId == null ? Set.of() : wishlist.wishlistedBookIds(memberId, bookIds);
        return new Context(currentPrices(editions, currencyId), ratings.ratings(bookIds), wished);
    }

    private BookSummary summary(Book b, Context ctx, UUID currencyId) {
        BookSummary base = bookMapper.toBookSummary(b);
        List<Edition> editions = sortedEditions(b);
        EditionSummary def = defaultEdition(editions, ctx.prices)
                .map(e -> editionSummary(e, ctx.prices.get(e.getId()), currencyId)).orElse(null);
        Set<BookFormat> formats = new LinkedHashSet<>();
        editions.forEach(e -> formats.add(formatOf(e)));
        return new BookSummary(base.id(), base.title(), base.slug(), base.coverImageUrl(),
                shortDescription(b.getDescription()), authorRefs(b), base.publisher(), genres(b), def,
                new ArrayList<>(formats), rating(ctx.ratings.get(b.getId())), ctx.wishlisted.contains(b.getId()));
    }

    private List<AuthorRef> authorRefs(Book b) {
        return b.getBookAuthors().stream().sorted(Comparator.comparingInt(BookAuthor::getAuthorOrder))
                .map(ba -> authorMapper.toAuthorRef(ba.getAuthor())).toList();
    }

    private List<CategoryRef> genres(Book b) {
        return b.getBookCategories().stream()
                .sorted(Comparator.comparing((BookCategory bc) -> !bc.isPrimary())
                        .thenComparing(bc -> bc.getCategory().getName()))
                .map(bc -> categoryMapper.toCategoryRef(bc.getCategory())).toList();
    }

    private static List<Edition> sortedEditions(Book b) {
        return b.getEditions().stream()
                .sorted(Comparator.comparing((Edition e) -> e.getFormat().getCode()).thenComparing(Edition::getIsbn13))
                .toList();
    }

    private static RatingSummary rating(RatingView r) {
        if (r == null || r.count() == 0) {
            return null;
        }
        int[] h = r.histogram();
        return new RatingSummary(r.average(), r.count(), new RatingSummary.Histogram(h[0], h[1], h[2], h[3], h[4]));
    }

    private Money money(EditionPrice p, UUID currencyId) {
        return p == null ? null : CommonMappings.money(p.getAmount(), currencyCodes.codeOf(currencyId));
    }

    private static BookFormat formatOf(Edition e) {
        return BookFormat.valueOf(e.getFormat().getCode());
    }

    private static DeliveryEstimate deliveryEstimate(Edition e) {
        return e.getFormat().isDigital() ? new DeliveryEstimate(null, null, true) : null;
    }

    private static String shortDescription(String description) {
        if (description == null || description.length() <= SHORT_DESCRIPTION_LENGTH) {
            return description;
        }
        int cut = description.lastIndexOf(' ', SHORT_DESCRIPTION_LENGTH);
        return description.substring(0, cut > 40 ? cut : SHORT_DESCRIPTION_LENGTH).trim() + "…";
    }
}
