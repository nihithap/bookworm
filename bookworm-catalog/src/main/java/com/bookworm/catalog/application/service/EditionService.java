package com.bookworm.catalog.application.service;

import com.bookworm.api.model.AvailabilityRequest;
import com.bookworm.api.model.EditionCreateRequest;
import com.bookworm.api.model.EditionResponse;
import com.bookworm.api.model.EditionUpdateRequest;
import com.bookworm.api.model.Money;
import com.bookworm.api.model.PriceRequest;
import com.bookworm.api.model.PriceResponse;
import com.bookworm.catalog.domain.model.AvailabilityStatus;
import com.bookworm.catalog.domain.model.Book;
import com.bookworm.catalog.domain.model.BookStatus;
import com.bookworm.catalog.domain.model.Currency;
import com.bookworm.catalog.domain.model.Edition;
import com.bookworm.catalog.domain.model.EditionPrice;
import com.bookworm.catalog.domain.model.Language;
import com.bookworm.catalog.domain.repository.BookFormatRepository;
import com.bookworm.catalog.domain.repository.CurrencyRepository;
import com.bookworm.catalog.domain.repository.EditionPriceRepository;
import com.bookworm.catalog.domain.repository.EditionRepository;
import com.bookworm.catalog.domain.repository.LanguageRepository;
import com.bookworm.catalog.domain.service.Isbn;
import com.bookworm.catalog.infrastructure.persistence.CurrencyCodeResolver;
import com.bookworm.catalog.web.mapper.EditionMapper;
import com.bookworm.catalog.web.mapper.EditionPriceMapper;
import com.bookworm.common.error.DomainException;
import com.bookworm.common.error.ErrorCode;
import com.bookworm.common.persistence.Versions;
import com.bookworm.common.security.CallerPrincipal;
import com.bookworm.contracts.port.StorePolicyPort;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Editions of a book and their prices (BK9 to BK15).
 *
 * <p>Price rule: for one edition and currency the periods never overlap. A new price closes the open one at its
 * {@code effectiveFrom}; {@code effectiveFrom} must be later than the start of the latest existing price.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class EditionService {

    private final BookService bookService;
    private final EditionRepository editions;
    private final EditionPriceRepository prices;
    private final BookFormatRepository formats;
    private final LanguageRepository languages;
    private final CurrencyRepository currencies;
    private final EditionMapper mapper;
    private final EditionPriceMapper priceMapper;
    private final BookAssembler assembler;
    private final CurrencyCodeResolver currencyCodes;
    private final StorePolicyPort storePolicy;

    @Transactional(readOnly = true)
    public List<EditionResponse> list(UUID bookId, CallerPrincipal caller) {
        Book b = visibleBook(bookId, caller);
        return assembler.editionResponses(b.getEditions().stream()
                .sorted(Comparator.comparing((Edition e) -> e.getFormat().getCode()).thenComparing(Edition::getIsbn13))
                .toList(), currency());
    }

    public EditionResponse create(UUID bookId, EditionCreateRequest request, CallerPrincipal caller) {
        Book b = bookService.require(bookId);
        if (b.getStatus() == BookStatus.DISCONTINUED) {
            throw DomainException.of(ErrorCode.BOOK_INVALID_STATE, "status", b.getStatus().name());
        }
        String isbn = request.isbn13().trim();
        if (!Isbn.isValid13(isbn)) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "isbn13 check digit is wrong", Map.of("field", "isbn13"));
        }
        if (editions.existsByIsbn13(isbn)) {
            throw DomainException.of(ErrorCode.EDITION_ISBN_ALREADY_EXISTS, "isbn13", isbn);
        }
        Edition e = mapper.toEntity(request);
        e.setIsbn13(isbn);
        e.setFormat(formats.findByCode(request.formatCode().name()).orElseThrow(
                () -> new DomainException(ErrorCode.VALIDATION_FAILED, "Unknown format", Map.of("field", "formatCode"))));
        e.setLanguage(languageOf(request.languageCode()));
        if (e.getAvailabilityStatus() == null) {
            e.setAvailabilityStatus(AvailabilityStatus.IN_STOCK);
        }
        b.addEdition(e);
        editions.saveAndFlush(e);
        if (request.initialPrice() != null) {
            addPrice(e, request.initialPrice(), null);
        }
        log.info("Edition {} added to book {} by {}", e.getId(), bookId, caller.logId());
        return response(e);
    }

    /** PUT with If-Match. Only the fields of {@link EditionUpdateRequest} change; format and ISBN are fixed. */
    public EditionResponse update(UUID bookId, UUID editionId, EditionUpdateRequest request, Long expectedVersion,
                                  CallerPrincipal caller) {
        Edition e = require(bookId, editionId);
        Versions.check(e, expectedVersion);
        mapper.update(request, e);
        if (request.languageCode() != null) {
            e.setLanguage(languageOf(request.languageCode()));
        }
        editions.saveAndFlush(e);
        log.info("Edition {} updated by {}", editionId, caller.logId());
        return response(e);
    }

    public void delete(UUID bookId, UUID editionId, Long expectedVersion, CallerPrincipal caller) {
        Edition e = require(bookId, editionId);
        Versions.check(e, expectedVersion);
        Book b = e.getBook();
        if (b.getStatus() == BookStatus.PUBLISHED && b.getEditions().size() <= 1) {
            throw new DomainException(ErrorCode.BOOK_LAST_EDITION_REQUIRED);
        }
        b.removeEdition(e); // orphan removal soft-deletes the row
        editions.flush();
        log.info("Edition {} deleted by {}", editionId, caller.logId());
    }

    public EditionResponse setAvailability(UUID bookId, UUID editionId, AvailabilityRequest request, Long expectedVersion,
                                           CallerPrincipal caller) {
        Edition e = require(bookId, editionId);
        Versions.check(e, expectedVersion);
        AvailabilityStatus next = AvailabilityStatus.valueOf(request.availabilityStatus().name());
        AvailabilityStatus before = e.getAvailabilityStatus();
        e.setAvailabilityStatus(next);
        editions.saveAndFlush(e);
        log.info("Edition {} availability {} -> {} by {}", editionId, before, next, caller.logId());
        return response(e);
    }

    @Transactional(readOnly = true)
    public List<PriceResponse> listPrices(UUID bookId, UUID editionId, String currencyCode) {
        Edition e = require(bookId, editionId);
        List<EditionPrice> all = e.getPrices().stream()
                .filter(p -> currencyCode == null || currencyCode.equals(p.getCurrency().getCode()))
                .sorted(Comparator.comparing(EditionPrice::getValidFrom).reversed()).toList();
        return priceMapper.toPriceResponseList(all, currencyCodes);
    }

    public PriceResponse createPrice(UUID bookId, UUID editionId, PriceRequest request, CallerPrincipal caller) {
        Edition e = require(bookId, editionId);
        EditionPrice p = addPrice(e, request.price(), request.effectiveFrom());
        log.info("Price {} set on edition {} by {}", p.getId(), editionId, caller.logId());
        return priceMapper.toPriceResponse(p, currencyCodes);
    }

    // ------------------------------------------------------------------ internals

    private EditionPrice addPrice(Edition e, Money money, Instant effectiveFrom) {
        Currency currency = currencies.findByCode(money.currency()).orElseThrow(() -> new DomainException(
                ErrorCode.VALIDATION_FAILED, "Unknown currency", Map.of("field", "price.currency")));
        BigDecimal amount;
        try {
            amount = new BigDecimal(money.amount());
        } catch (NumberFormatException ex) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "Amount is not a number", Map.of("field", "price.amount"));
        }
        if (amount.signum() < 0 || amount.stripTrailingZeros().scale() > currency.getMinorUnit()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED,
                    "Amount must be >= 0 with at most " + currency.getMinorUnit() + " decimals", Map.of("field", "price.amount"));
        }
        Instant from = effectiveFrom == null ? Instant.now() : effectiveFrom;

        EditionPrice latest = prices.findByEditionIdAndCurrencyId(e.getId(), currency.getId()).stream()
                .max(Comparator.comparing(EditionPrice::getValidFrom)).orElse(null);
        if (latest != null) {
            if (!from.isAfter(latest.getValidFrom())) {
                throw new DomainException(ErrorCode.PRICE_EFFECTIVE_FROM_INVALID);
            }
            if (latest.getValidTo() != null && from.isBefore(latest.getValidTo())) {
                throw new DomainException(ErrorCode.PRICE_PERIOD_OVERLAP);
            }
            if (latest.getValidTo() == null || latest.getValidTo().isAfter(from)) {
                latest.setValidTo(from);
                prices.saveAndFlush(latest); // close the open period before the new one is inserted
            }
        }
        EditionPrice p = priceMapper.toEntity(new PriceRequest(money, from));
        p.setAmount(amount);
        p.setValidFrom(from);
        p.setCurrency(currency);
        e.addEditionPrice(p);
        return prices.saveAndFlush(p);
    }

    private Language languageOf(String code) {
        return languages.findByIsoCode(code).orElseThrow(() -> new DomainException(
                ErrorCode.VALIDATION_FAILED, "Unknown language", Map.of("field", "languageCode")));
    }

    private Edition require(UUID bookId, UUID editionId) {
        Edition e = editions.findWithDetailsById(editionId).orElseThrow(() -> DomainException.notFound("Edition"));
        if (!e.getBook().getId().equals(bookId)) {
            throw DomainException.notFound("Edition");
        }
        return e;
    }

    private Book visibleBook(UUID bookId, CallerPrincipal caller) {
        Book b = bookService.require(bookId);
        boolean manager = caller != null && (caller.isSystem() || caller.hasRole(BookService.MANAGER_ROLE));
        if (b.getStatus() != BookStatus.PUBLISHED && !manager) {
            throw DomainException.notFound("Book");
        }
        return b;
    }

    private EditionResponse response(Edition e) {
        UUID currency = currency();
        return assembler.editionResponse(e, assembler.currentPrices(List.of(e), currency).get(e.getId()), currency);
    }

    private UUID currency() {
        return storePolicy.defaultStorePolicy().currencyId();
    }
}
