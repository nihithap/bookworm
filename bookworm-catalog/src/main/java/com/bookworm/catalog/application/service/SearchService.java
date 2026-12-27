package com.bookworm.catalog.application.service;

import com.bookworm.api.model.BookFormat;
import com.bookworm.api.model.BookSummary;
import com.bookworm.api.model.CategoryRef;
import com.bookworm.api.model.Facets;
import com.bookworm.api.model.FilterOptionsResponse;
import com.bookworm.api.model.Money;
import com.bookworm.api.model.SearchBooksResponse;
import com.bookworm.api.model.SuggestionResponse;
import com.bookworm.api.mapping.CommonMappings;
import com.bookworm.catalog.application.query.BookQuery;
import com.bookworm.catalog.domain.model.Author;
import com.bookworm.catalog.domain.model.Book;
import com.bookworm.catalog.domain.model.BookCategory;
import com.bookworm.catalog.domain.model.BookStatus;
import com.bookworm.catalog.domain.model.Category;
import com.bookworm.catalog.domain.model.Edition;
import com.bookworm.catalog.domain.model.Publisher;
import com.bookworm.catalog.domain.repository.AuthorRepository;
import com.bookworm.catalog.domain.repository.BookRepository;
import com.bookworm.catalog.domain.repository.CategoryRepository;
import com.bookworm.catalog.domain.repository.PublisherRepository;
import com.bookworm.catalog.infrastructure.persistence.CatalogStats;
import com.bookworm.catalog.infrastructure.persistence.CurrencyCodeResolver;
import com.bookworm.catalog.web.mapper.CategoryMapper;
import com.bookworm.common.error.DomainException;
import com.bookworm.common.error.ErrorCode;
import com.bookworm.common.persistence.Specs;
import com.bookworm.common.security.CallerPrincipal;
import com.bookworm.contracts.port.StorePolicyPort;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Search (SR1 to SR3), built on the relational filters of {@link BookService}. There is no search engine, so facets
 * are computed in memory over at most {@value #FACET_SAMPLE} matching books, and spelling correction,
 * rating sort and the {@code minRating} filter are not offered.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SearchService {

    static final int FACET_SAMPLE = 500;
    private static final int MAX_SUGGESTIONS = 10;

    private final BookService bookService;
    private final BookAssembler assembler;
    private final AuthorRepository authors;
    private final PublisherRepository publishers;
    private final CategoryRepository categories;
    private final BookRepository books;
    private final CategoryMapper categoryMapper;
    private final ReferenceDataService reference;
    private final CatalogStats stats;
    private final CurrencyCodeResolver currencyCodes;
    private final StorePolicyPort storePolicy;

    public SearchBooksResponse search(BookQuery query, boolean includeFacets, Pageable pageable, CallerPrincipal caller) {
        if (isEmpty(query)) {
            throw new DomainException(ErrorCode.SEARCH_QUERY_REQUIRED);
        }
        UUID currency = storePolicy.defaultStorePolicy().currencyId();
        Page<Book> page = bookService.searchPage(query, pageable, caller);
        UUID memberId = caller != null && caller.isMember() ? caller.memberId() : null;
        List<BookSummary> content = assembler.summaries(page.getContent(), currency, memberId);
        Facets facets = null;
        if (includeFacets) {
            Page<Book> sample = bookService.searchPage(query, PageRequest.of(0, FACET_SAMPLE), caller);
            facets = facets(sample.getContent(), currency);
        }
        log.debug("Search returned {} of {} books", content.size(), page.getTotalElements());
        return new SearchBooksResponse(page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages(),
                content, query.text(), null, facets);
    }

    public SuggestionResponse suggestions(String q, int limit) {
        if (q == null || q.trim().length() < 2) {
            return new SuggestionResponse(List.of(), List.of(), List.of(), List.of());
        }
        Pageable top = PageRequest.of(0, Math.max(1, Math.min(limit, MAX_SUGGESTIONS)));
        String term = q.trim();
        Specification<Book> published = (root, query, cb) -> cb.equal(root.get("status"), BookStatus.PUBLISHED);
        return new SuggestionResponse(
                books.findAll(published.and(Specs.containsIgnoreCase("title", term)), top).stream()
                        .map(b -> new SuggestionResponse.Book(b.getId(), b.getTitle(), b.getCoverImageUrl())).toList(),
                authors.findAll(Specs.<Author>containsIgnoreCase("displayName", term), top).stream()
                        .map(a -> new SuggestionResponse.Author(a.getId(), a.getDisplayName())).toList(),
                categories.findAll(Specs.<Category>containsIgnoreCase("name", term), top).stream()
                        .map(c -> new SuggestionResponse.Category(c.getId(), c.getName())).toList(),
                publishers.findAll(Specs.<Publisher>containsIgnoreCase("name", term), top).stream()
                        .map(p -> new SuggestionResponse.Publisher(p.getId(), p.getName())).toList());
    }

    /** Values a client can offer in filter widgets. {@code categoryId} narrows the category list to its children. */
    public FilterOptionsResponse filters(UUID categoryId) {
        UUID currency = storePolicy.defaultStorePolicy().currencyId();
        BigDecimal[] range = stats.priceRange(currency, Instant.now());
        String code = currencyCodes.codeOf(currency);
        FilterOptionsResponse.PriceRange priceRange = range[0] == null ? null : new FilterOptionsResponse.PriceRange(
                CommonMappings.money(range[0], code), CommonMappings.money(range[1], code));
        List<CategoryRef> cats = categories.findAll().stream()
                .filter(c -> categoryId == null
                        ? c.getParentCategory() == null
                        : c.getParentCategory() != null && c.getParentCategory().getId().equals(categoryId))
                .sorted(Comparator.comparingInt(Category::getSortOrder).thenComparing(Category::getName))
                .map(categoryMapper::toCategoryRef).toList();
        return new FilterOptionsResponse(reference.languages(), reference.bookFormats(), priceRange,
                List.of(new FilterOptionsResponse.SortOption("relevance", "Relevance"),
                        new FilterOptionsResponse.SortOption("price,asc", "Price: low to high"),
                        new FilterOptionsResponse.SortOption("price,desc", "Price: high to low"),
                        new FilterOptionsResponse.SortOption("publishedAt,desc", "Newest"),
                        new FilterOptionsResponse.SortOption("title,asc", "Title A-Z")), cats);
    }

    // ------------------------------------------------------------------

    private Facets facets(List<Book> sample, UUID currency) {
        Map<UUID, Category> cat = new LinkedHashMap<>();
        Map<UUID, Integer> catCount = new LinkedHashMap<>();
        Map<String, Integer> langCount = new LinkedHashMap<>();
        Map<String, String> langName = new LinkedHashMap<>();
        Map<BookFormat, Integer> formatCount = new LinkedHashMap<>();
        Map<UUID, Author> auth = new LinkedHashMap<>();
        Map<UUID, Integer> authCount = new LinkedHashMap<>();
        Map<UUID, Publisher> pub = new LinkedHashMap<>();
        Map<UUID, Integer> pubCount = new LinkedHashMap<>();
        List<BigDecimal> bookPrices = new java.util.ArrayList<>();

        for (Book b : sample) {
            for (BookCategory bc : b.getBookCategories()) {
                cat.put(bc.getCategory().getId(), bc.getCategory());
                catCount.merge(bc.getCategory().getId(), 1, Integer::sum);
            }
            b.getBookAuthors().forEach(ba -> {
                auth.put(ba.getAuthor().getId(), ba.getAuthor());
                authCount.merge(ba.getAuthor().getId(), 1, Integer::sum);
            });
            if (b.getPublisher() != null) {
                pub.put(b.getPublisher().getId(), b.getPublisher());
                pubCount.merge(b.getPublisher().getId(), 1, Integer::sum);
            }
            Set<String> langs = new LinkedHashSet<>();
            Set<BookFormat> fmts = new LinkedHashSet<>();
            for (Edition e : b.getEditions()) {
                langs.add(e.getLanguage().getIsoCode());
                langName.put(e.getLanguage().getIsoCode(), e.getLanguage().getName());
                fmts.add(BookFormat.valueOf(e.getFormat().getCode()));
            }
            langs.forEach(l -> langCount.merge(l, 1, Integer::sum));
            fmts.forEach(f -> formatCount.merge(f, 1, Integer::sum));
        }
        List<Edition> all = sample.stream().flatMap(b -> b.getEditions().stream()).toList();
        assembler.currentPrices(all, currency).values().forEach(p -> bookPrices.add(p.getAmount()));

        return new Facets(
                catCount.entrySet().stream().map(e -> new Facets.Category(e.getKey(), cat.get(e.getKey()).getName(), e.getValue())).toList(),
                langCount.entrySet().stream().map(e -> new Facets.Language(e.getKey(), langName.get(e.getKey()), e.getValue())).toList(),
                formatCount.entrySet().stream().map(e -> new Facets.Format(e.getKey(), e.getValue())).toList(),
                priceBuckets(bookPrices),
                authCount.entrySet().stream().map(e -> new Facets.Author(e.getKey(), auth.get(e.getKey()).getDisplayName(), e.getValue())).toList(),
                pubCount.entrySet().stream().map(e -> new Facets.Publisher(e.getKey(), pub.get(e.getKey()).getName(), e.getValue())).toList());
    }

    /** Fixed 250-wide buckets from 0, up to the highest price seen. */
    private static List<Facets.PriceBucket> priceBuckets(List<BigDecimal> prices) {
        if (prices.isEmpty()) {
            return List.of();
        }
        BigDecimal width = BigDecimal.valueOf(250);
        Map<Integer, Integer> counts = new java.util.TreeMap<>();
        for (BigDecimal p : prices) {
            counts.merge(p.divideToIntegralValue(width).intValue(), 1, Integer::sum);
        }
        return counts.entrySet().stream().map(e -> new Facets.PriceBucket(
                width.multiply(BigDecimal.valueOf(e.getKey())), width.multiply(BigDecimal.valueOf(e.getKey() + 1)),
                e.getValue())).toList();
    }

    private static boolean isEmpty(BookQuery q) {
        return (q.text() == null || q.text().isBlank()) && (q.categoryIds() == null || q.categoryIds().isEmpty())
                && q.authorId() == null && q.publisherId() == null
                && (q.languages() == null || q.languages().isEmpty()) && (q.formats() == null || q.formats().isEmpty())
                && q.minPrice() == null && q.maxPrice() == null && q.availability() == null;
    }
}
