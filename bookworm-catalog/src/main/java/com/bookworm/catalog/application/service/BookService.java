package com.bookworm.catalog.application.service;

import com.bookworm.api.model.BookDetailResponse;
import com.bookworm.api.model.BookRequest;
import com.bookworm.api.model.PageOfBookSummary;
import com.bookworm.catalog.application.query.BookQuery;
import com.bookworm.catalog.domain.model.Author;
import com.bookworm.catalog.domain.model.AvailabilityStatus;
import com.bookworm.catalog.domain.model.Book;
import com.bookworm.catalog.domain.model.BookAuthor;
import com.bookworm.catalog.domain.model.BookCategory;
import com.bookworm.catalog.domain.model.BookStatus;
import com.bookworm.catalog.domain.model.Category;
import com.bookworm.catalog.domain.model.Edition;
import com.bookworm.catalog.domain.model.Publisher;
import com.bookworm.catalog.domain.repository.AuthorRepository;
import com.bookworm.catalog.domain.repository.BookRepository;
import com.bookworm.catalog.domain.repository.BookSearchCriteria;
import com.bookworm.catalog.domain.repository.BookSearchRepository;
import com.bookworm.catalog.domain.repository.BookSort;
import com.bookworm.catalog.domain.repository.CategoryRepository;
import com.bookworm.catalog.domain.repository.PublisherRepository;
import com.bookworm.catalog.domain.service.Slugs;
import com.bookworm.catalog.web.mapper.BookMapper;
import com.bookworm.common.error.DomainException;
import com.bookworm.common.error.ErrorCode;
import com.bookworm.common.persistence.Versions;
import com.bookworm.common.security.CallerPrincipal;
import com.bookworm.contracts.port.StorePolicyPort;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Books (BK1 to BK8): listing, CRUD and the publication lifecycle.
 *
 * <pre>
 * DRAFT ---publish---> PUBLISHED ---unpublish---> UNPUBLISHED ---publish---> PUBLISHED
 *                      PUBLISHED / UNPUBLISHED ---discontinue---> DISCONTINUED (final)
 * </pre>
 *
 * A book can be published only when it has a cover image, a primary category and at least one edition with a
 * current price in the store currency. Only CATALOG_MANAGER sees books that are not PUBLISHED.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class BookService {

    public static final String MANAGER_ROLE = "CATALOG_MANAGER";

    private final BookRepository books;
    private final BookSearchRepository search;
    private final AuthorRepository authors;
    private final PublisherRepository publishers;
    private final CategoryRepository categories;
    private final BookMapper mapper;
    private final BookAssembler assembler;
    private final StorePolicyPort storePolicy;

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public PageOfBookSummary list(BookQuery query, Pageable pageable, CallerPrincipal caller) {
        Page<Book> page = searchPage(query, pageable, caller);
        UUID currency = storePolicy.defaultStorePolicy().currencyId();
        return new PageOfBookSummary(page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages(),
                assembler.summaries(page.getContent(), currency, memberOf(caller)));
    }

    /** The matching page of books. Shared with the search service, which adds facets. */
    @Transactional(readOnly = true)
    public Page<Book> searchPage(BookQuery q, Pageable pageable, CallerPrincipal caller) {
        UUID currency = storePolicy.defaultStorePolicy().currencyId();
        boolean manager = isManager(caller);
        if ((q.minPrice() != null && q.maxPrice() != null && q.minPrice().compareTo(q.maxPrice()) > 0)) {
            throw new DomainException(ErrorCode.BOOK_INVALID_PRICE_RANGE);
        }
        BookSearchCriteria criteria = BookSearchCriteria.builder()
                .text(q.text() == null || q.text().isBlank() ? null : q.text().trim())
                .categoryIds(expandCategories(q.categoryIds()))
                .authorId(q.authorId())
                .publisherId(q.publisherId())
                .languageCode(first(q.languages()))
                .formatCode(first(q.formats()))
                .availability(q.availability() == null ? null : AvailabilityStatus.valueOf(q.availability()))
                .currencyId(currency)
                .minPrice(q.minPrice())
                .maxPrice(q.maxPrice())
                .status(manager ? q.status() : BookStatus.PUBLISHED)
                .sort(sortOf(q))
                .build();
        return search.search(criteria, pageable);
    }

    @Transactional(readOnly = true)
    public BookDetailResponse get(UUID id, CallerPrincipal caller) {
        Book b = require(id);
        if (b.getStatus() != BookStatus.PUBLISHED && !isManager(caller)) {
            throw DomainException.notFound("Book");
        }
        return assembler.detail(b, storePolicy.defaultStorePolicy().currencyId(), memberOf(caller));
    }

    // ------------------------------------------------------------------ writes

    public BookDetailResponse create(BookRequest request, CallerPrincipal caller) {
        Book b = mapper.toEntity(request);
        b.setStatus(BookStatus.DRAFT);
        b.setPublisher(publisherOf(request));
        String slug = b.getSlug() != null ? b.getSlug() : Slugs.of(b.getTitle());
        if (request.slug() != null && books.existsBySlug(slug)) {
            throw new DomainException(ErrorCode.BOOK_SLUG_ALREADY_EXISTS);
        }
        b.setSlug(Slugs.unique(slug, books::existsBySlug));
        books.saveAndFlush(b);
        replaceLinks(b, request);
        books.saveAndFlush(b);
        log.info("Book {} created as DRAFT by {}", b.getId(), caller.logId());
        return detail(b);
    }

    public BookDetailResponse update(UUID id, BookRequest request, Long expectedVersion, CallerPrincipal caller) {
        Book b = require(id);
        Versions.check(b, expectedVersion);
        String slug = request.slug() != null && !request.slug().isBlank() ? request.slug().trim()
                : Slugs.of(request.title().trim());
        boolean clash = books.findBySlug(slug).filter(o -> !o.getId().equals(id)).isPresent();
        if (clash && request.slug() != null) {
            throw new DomainException(ErrorCode.BOOK_SLUG_ALREADY_EXISTS);
        }
        if (clash) {
            slug = Slugs.unique(slug, s -> books.findBySlug(s).filter(o -> !o.getId().equals(id)).isPresent());
        }
        Publisher publisher = publisherOf(request);
        mapper.update(request, b);
        b.setSlug(slug);
        b.setPublisher(publisher);
        replaceLinks(b, request);
        if (b.getStatus() == BookStatus.PUBLISHED) {
            List<String> missing = missingForPublication(b);
            if (!missing.isEmpty()) {
                throw new DomainException(ErrorCode.BOOK_NOT_PUBLISHABLE, "A published book must keep: " + missing,
                        Map.of("missing", missing));
            }
        }
        books.saveAndFlush(b);
        log.info("Book {} updated by {}", id, caller.logId());
        return detail(b);
    }

    /** Soft delete. A PUBLISHED book must be unpublished first. Its editions are deleted with it. */
    public void delete(UUID id, Long expectedVersion, CallerPrincipal caller) {
        Book b = require(id);
        Versions.check(b, expectedVersion);
        if (b.getStatus() == BookStatus.PUBLISHED) {
            log.warn("Delete of book {} refused: still PUBLISHED", id);
            throw new DomainException(ErrorCode.BOOK_INVALID_STATE, "Unpublish the book before deleting it");
        }
        new ArrayList<>(b.getEditions()).forEach(b::removeEdition);
        books.delete(b);
        log.info("Book {} deleted by {}", id, caller.logId());
    }

    public BookDetailResponse publish(UUID id, Long expectedVersion, CallerPrincipal caller) {
        Book b = require(id);
        Versions.check(b, expectedVersion);
        requireStatus(b, BookStatus.DRAFT, BookStatus.UNPUBLISHED);
        List<String> missing = missingForPublication(b);
        if (!missing.isEmpty()) {
            log.warn("Publish of book {} refused: missing {}", id, missing);
            throw new DomainException(ErrorCode.BOOK_NOT_PUBLISHABLE, "Missing: " + missing, Map.of("missing", missing));
        }
        b.setStatus(BookStatus.PUBLISHED);
        if (b.getPublishedAt() == null) {
            b.setPublishedAt(Instant.now());
        }
        books.saveAndFlush(b);
        log.info("Book {} published by {}", id, caller.logId());
        return detail(b);
    }

    public BookDetailResponse unpublish(UUID id, Long expectedVersion, CallerPrincipal caller) {
        Book b = require(id);
        Versions.check(b, expectedVersion);
        requireStatus(b, BookStatus.PUBLISHED);
        b.setStatus(BookStatus.UNPUBLISHED);
        books.saveAndFlush(b);
        log.info("Book {} unpublished by {}", id, caller.logId());
        return detail(b);
    }

    public BookDetailResponse discontinue(UUID id, Long expectedVersion, CallerPrincipal caller) {
        Book b = require(id);
        Versions.check(b, expectedVersion);
        requireStatus(b, BookStatus.PUBLISHED, BookStatus.UNPUBLISHED);
        b.setStatus(BookStatus.DISCONTINUED);
        b.getEditions().forEach(e -> e.setAvailabilityStatus(AvailabilityStatus.DISCONTINUED));
        books.saveAndFlush(b);
        log.info("Book {} discontinued by {}", id, caller.logId());
        return detail(b);
    }

    /** The book including soft-deleted-free editions, or 404. Used by the edition service. */
    @Transactional(readOnly = true)
    public Book require(UUID id) {
        return books.findWithDetailsById(id).orElseThrow(() -> DomainException.notFound("Book"));
    }

    // ------------------------------------------------------------------ internals

    private BookDetailResponse detail(Book b) {
        return assembler.detail(b, storePolicy.defaultStorePolicy().currencyId(), null);
    }

    private void requireStatus(Book b, BookStatus... allowed) {
        for (BookStatus s : allowed) {
            if (b.getStatus() == s) {
                return;
            }
        }
        log.warn("Book {} is {}, action refused", b.getId(), b.getStatus());
        throw DomainException.of(ErrorCode.BOOK_INVALID_STATE, "status", b.getStatus().name());
    }

    /** What a book still needs before it may be PUBLISHED. */
    private List<String> missingForPublication(Book b) {
        List<String> missing = new ArrayList<>();
        if (b.getCoverImageUrl() == null || b.getCoverImageUrl().isBlank()) {
            missing.add("coverImageUrl");
        }
        if (b.getBookCategories().stream().noneMatch(BookCategory::isPrimary)) {
            missing.add("primaryCategory");
        }
        UUID currency = storePolicy.defaultStorePolicy().currencyId();
        List<Edition> editions = new ArrayList<>(b.getEditions());
        boolean priced = !editions.isEmpty() && !assembler.currentPrices(editions, currency).isEmpty();
        if (!priced) {
            missing.add("pricedEdition");
        }
        return missing;
    }

    private Publisher publisherOf(BookRequest r) {
        if (r.publisherId() == null) {
            return null;
        }
        return publishers.findById(r.publisherId()).orElseThrow(() -> new DomainException(
                ErrorCode.BOOK_REFERENCE_NOT_FOUND, "Publisher not found", Map.of("field", "publisherId")));
    }

    /** Replaces the author and category links so that they equal the request. */
    private void replaceLinks(Book b, BookRequest r) {
        Set<UUID> authorIds = r.authorIds() == null ? Set.of() : new LinkedHashSet<>(r.authorIds());
        Set<UUID> categoryIds = r.categoryIds() == null ? new LinkedHashSet<>() : new LinkedHashSet<>(r.categoryIds());
        if (r.primaryCategoryId() != null && !categoryIds.contains(r.primaryCategoryId())) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "primaryCategoryId must be one of categoryIds",
                    Map.of("field", "primaryCategoryId"));
        }
        Map<UUID, Author> foundAuthors = new HashMap<>();
        authors.findAllById(authorIds).forEach(a -> foundAuthors.put(a.getId(), a));
        if (foundAuthors.size() != authorIds.size()) {
            throw new DomainException(ErrorCode.BOOK_REFERENCE_NOT_FOUND, "Author not found", Map.of("field", "authorIds"));
        }
        Map<UUID, Category> foundCategories = new HashMap<>();
        categories.findAllById(categoryIds).forEach(c -> foundCategories.put(c.getId(), c));
        if (foundCategories.size() != categoryIds.size()) {
            throw new DomainException(ErrorCode.BOOK_REFERENCE_NOT_FOUND, "Category not found", Map.of("field", "categoryIds"));
        }

        List<UUID> currentAuthors = b.getBookAuthors().stream()
                .sorted(java.util.Comparator.comparingInt(BookAuthor::getAuthorOrder))
                .map(ba -> ba.getAuthor().getId()).toList();
        if (!currentAuthors.equals(new ArrayList<>(authorIds))) {
            new ArrayList<>(b.getBookAuthors()).forEach(b::removeBookAuthor);
            books.flush(); // free the unique (book, author_order) slots before inserting
            short order = 1;
            for (UUID id : authorIds) {
                BookAuthor ba = new BookAuthor();
                ba.setAuthor(foundAuthors.get(id));
                ba.setAuthorOrder(order++);
                b.addBookAuthor(ba);
            }
        }

        Map<UUID, Boolean> currentCats = new LinkedHashMap<>();
        b.getBookCategories().forEach(bc -> currentCats.put(bc.getCategory().getId(), bc.isPrimary()));
        Map<UUID, Boolean> wanted = new LinkedHashMap<>();
        categoryIds.forEach(id -> wanted.put(id, id.equals(r.primaryCategoryId())));
        if (!currentCats.equals(wanted)) {
            new ArrayList<>(b.getBookCategories()).forEach(b::removeBookCategory);
            books.flush();
            for (UUID id : categoryIds) {
                BookCategory bc = new BookCategory();
                bc.setCategory(foundCategories.get(id));
                bc.setPrimary(id.equals(r.primaryCategoryId()));
                b.addBookCategory(bc);
            }
        }
    }

    /** The given categories plus all their descendants, or null when no category filter was given. */
    private Set<UUID> expandCategories(Set<UUID> ids) {
        if (ids == null || ids.isEmpty()) {
            return null;
        }
        Map<UUID, List<UUID>> children = new HashMap<>();
        for (Category c : categories.findAll()) {
            if (c.getParentCategory() != null) {
                children.computeIfAbsent(c.getParentCategory().getId(), k -> new ArrayList<>()).add(c.getId());
            }
        }
        Set<UUID> out = new HashSet<>(ids);
        List<UUID> queue = new ArrayList<>(ids);
        while (!queue.isEmpty()) {
            for (UUID child : children.getOrDefault(queue.remove(queue.size() - 1), List.of())) {
                if (out.add(child)) {
                    queue.add(child);
                }
            }
        }
        return out;
    }

    private static BookSort sortOf(BookQuery q) {
        String s = q.sort() == null ? "" : q.sort().trim().toLowerCase();
        return switch (s) {
            case "price,asc" -> BookSort.PRICE_LOW_HIGH;
            case "price,desc" -> BookSort.PRICE_HIGH_LOW;
            case "title,asc" -> BookSort.TITLE;
            case "relevance" -> q.text() == null || q.text().isBlank() ? BookSort.NEWEST : BookSort.RELEVANCE;
            default -> BookSort.NEWEST; // publishedAt,desc, and rating,desc which is not sortable yet
        };
    }

    private static String first(List<String> l) {
        return l == null || l.isEmpty() ? null : l.get(0);
    }

    private static boolean isManager(CallerPrincipal caller) {
        return caller != null && (caller.isSystem() || caller.hasRole(MANAGER_ROLE));
    }

    private static UUID memberOf(CallerPrincipal caller) {
        return caller != null && caller.isMember() ? caller.memberId() : null;
    }
}
