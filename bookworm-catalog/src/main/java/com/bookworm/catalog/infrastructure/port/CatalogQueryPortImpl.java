package com.bookworm.catalog.infrastructure.port;

import com.bookworm.api.model.AuthorResponse;
import com.bookworm.api.model.BookMini;
import com.bookworm.catalog.application.query.BookQuery;
import com.bookworm.catalog.application.service.AuthorService;
import com.bookworm.catalog.application.service.BookService;
import org.springframework.data.domain.PageRequest;
import com.bookworm.api.model.BookSummary;
import com.bookworm.api.model.EditionSummary;
import com.bookworm.catalog.application.service.BookAssembler;
import com.bookworm.catalog.domain.model.Book;
import com.bookworm.catalog.domain.model.BookCategory;
import com.bookworm.catalog.domain.model.BookStatus;
import com.bookworm.catalog.domain.model.Category;
import com.bookworm.catalog.domain.model.Edition;
import com.bookworm.catalog.domain.model.EditionPrice;
import com.bookworm.catalog.domain.repository.BookRepository;
import com.bookworm.catalog.domain.repository.CategoryRepository;
import com.bookworm.catalog.domain.repository.EditionRepository;
import com.bookworm.contracts.port.CatalogQueryPort;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** The catalog as other modules see it. Joins the caller's transaction. */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CatalogQueryPortImpl implements CatalogQueryPort {

    private final EditionRepository editions;
    private final BookRepository books;
    private final CategoryRepository categories;
    private final BookAssembler assembler;
    private final AuthorService authorService;
    private final BookService bookService;

    @Override
    public Map<UUID, EditionView> editions(Collection<UUID> editionIds, UUID currencyId) {
        List<Edition> found = editions.findAllById(editionIds);
        Map<UUID, EditionPrice> prices = assembler.currentPrices(found, currencyId);
        Map<UUID, EditionView> out = new LinkedHashMap<>();
        for (Edition e : found) {
            out.put(e.getId(), view(e, prices.get(e.getId())));
        }
        return out;
    }

    @Override
    public Optional<EditionView> defaultEdition(UUID bookId, UUID currencyId) {
        return books.findWithDetailsById(bookId).flatMap(b -> {
            List<Edition> es = List.copyOf(b.getEditions());
            Map<UUID, EditionPrice> prices = assembler.currentPrices(es, currencyId);
            return assembler.defaultEdition(es, prices).map(e -> view(e, prices.get(e.getId())));
        });
    }

    @Override
    public Set<UUID> visibleBookIds(Collection<UUID> bookIds) {
        return books.findAllById(bookIds).stream().filter(b -> b.getStatus() == BookStatus.PUBLISHED)
                .map(Book::getId).collect(Collectors.toSet());
    }

    @Override
    public Map<UUID, UUID> bookIdsOfEditions(Collection<UUID> editionIds) {
        Map<UUID, UUID> out = new HashMap<>();
        editions.findAllById(editionIds).forEach(e -> out.put(e.getId(), e.getBook().getId()));
        return out;
    }

    @Override
    public Map<UUID, Set<UUID>> categoryIdsWithAncestors(Collection<UUID> bookIds) {
        Map<UUID, Category> all = new HashMap<>();
        categories.findAll().forEach(c -> all.put(c.getId(), c));
        Map<UUID, Set<UUID>> out = new HashMap<>();
        for (Book b : books.findAllById(bookIds)) {
            Set<UUID> ids = new HashSet<>();
            for (BookCategory bc : b.getBookCategories()) {
                for (Category c = all.get(bc.getCategory().getId()); c != null;
                     c = c.getParentCategory() == null ? null : all.get(c.getParentCategory().getId())) {
                    ids.add(c.getId());
                }
            }
            out.put(b.getId(), ids);
        }
        return out;
    }

    @Override
    public Map<UUID, BookMini> bookMinis(Collection<UUID> bookIds) {
        return assembler.minis(books.findAllById(bookIds));
    }

    @Override
    public Map<UUID, EditionSummary> editionSummaries(Collection<UUID> editionIds, UUID currencyId) {
        return assembler.editionSummaries(editions.findAllById(editionIds), currencyId);
    }

    @Override
    public Map<UUID, BookSummary> bookSummaries(Collection<UUID> bookIds, UUID currencyId, UUID memberId) {
        List<Book> found = books.findAllById(bookIds);
        List<BookSummary> summaries = assembler.summaries(found, currencyId, memberId);
        Map<UUID, BookSummary> out = new LinkedHashMap<>();
        for (BookSummary s : summaries) {
            out.put(s.id(), s);
        }
        return out;
    }

    @Override
    public Map<UUID, AuthorResponse> authors(Collection<UUID> authorIds, UUID memberId) {
        Map<UUID, AuthorResponse> out = new LinkedHashMap<>();
        authorService.byIds(authorIds, memberId).forEach(a -> out.put(a.id(), a));
        return out;
    }

    @Override
    public List<BookSummary> latestBooksOfAuthor(UUID authorId, int limit, UUID currencyId, UUID memberId) {
        BookQuery q = BookQuery.empty().withAuthor(authorId).withSort("publishedAt,desc");
        List<Book> found = bookService.searchPage(q, PageRequest.of(0, limit), null).getContent();
        return assembler.summaries(found, currencyId, memberId);
    }

    private static EditionView view(Edition e, EditionPrice price) {
        Book b = e.getBook();
        return new EditionView(e.getId(), b.getId(), b.getTitle(), e.getIsbn13(), e.getFormat().getCode(),
                e.getFormat().isDigital(), e.getAvailabilityStatus().name(), BookAssembler.isSellable(e, price),
                price == null ? null : price.getAmount(), e.getWeightGrams());
    }
}
