package com.bookworm.catalog.web.controller;

import com.bookworm.api.model.ErrorResponse;
import com.bookworm.api.model.FilterOptionsResponse;
import com.bookworm.api.model.SearchBooksResponse;
import com.bookworm.api.model.SuggestionResponse;
import com.bookworm.catalog.application.service.SearchService;
import com.bookworm.common.security.CallerPrincipal;
import com.bookworm.platform.web.Caller;
import com.bookworm.platform.web.Paging;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Full-text search, suggestions and filter options.
 *
 * <p>Operations SR1, SR2, SR3 of {@code openapi.yaml}. Role checks for staff-only operations are made here; ownership checks are made by the service.
 */
@RestController
@RequestMapping("/api/v1")
@Validated
@RequiredArgsConstructor
@Tag(name = "Search")
public class SearchController {

    private final SearchService search;

    @Operation(operationId = "searchBooks",
            summary = "Search books",
            description = """
                **Access:** Public / Guest.
                """,
            security = {@SecurityRequirement(name = "bearerAuth"), @SecurityRequirement(name = "guestToken")})
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = "application/json", schema = @Schema(implementation = SearchBooksResponse.class))),
            @ApiResponse(responseCode = "400", description = "`VALIDATION_FAILED`: A field or parameter is invalid. details[] lists each field. `SEARCH_INVALID_PRICE_RANGE`: minPrice > maxPrice.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "422", description = "`SEARCH_QUERY_REQUIRED`: No q and no filter.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "503", description = "`SEARCH_UNAVAILABLE`: Search index unavailable. Clients may fall back to GET /books.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @GetMapping(path = "/search/books", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<SearchBooksResponse> searchBooks(
            @Parameter(description = "Matches title, subtitle, description, author and publisher name. Required unless at least one filter is given.") @RequestParam(name = "q", required = false) @Size(min = 2, max = 200) String q,
            @Parameter(description = "Repeatable, at most 5. Includes descendants.") @RequestParam(name = "categoryId", required = false) List<UUID> categoryId,
            @RequestParam(name = "authorId", required = false) UUID authorId,
            @RequestParam(name = "publisherId", required = false) UUID publisherId,
            @Parameter(description = "Repeatable language code.") @RequestParam(name = "language", required = false) List<@Pattern(regexp = "^[a-z]{2,3}$") String> language,
            @Parameter(description = "Repeatable.") @RequestParam(name = "format", required = false) List<@Pattern(regexp = "^(PAPERBACK|HARDCOVER|EBOOK)$") String> format,
            @RequestParam(name = "minPrice", required = false) @DecimalMin("0") BigDecimal minPrice,
            @Parameter(description = "Not less than `minPrice`.") @RequestParam(name = "maxPrice", required = false) @DecimalMin("0") BigDecimal maxPrice,
            @RequestParam(name = "minRating", required = false) @DecimalMin("1") @DecimalMax("5") BigDecimal minRating,
            @Parameter(schema = @Schema(type = "string", allowableValues = {"IN_STOCK", "OUT_OF_STOCK", "PRE_ORDER"})) @RequestParam(name = "availability", required = false) @Pattern(regexp = "^(IN_STOCK|OUT_OF_STOCK|PRE_ORDER)$") String availability,
            @Parameter(description = "Adds `deliveryEstimate` to each card.") @RequestParam(name = "pincode", required = false) @Pattern(regexp = "^[0-9]{6}$") String pincode,
            @Parameter(description = "`relevance` requires `q`.", schema = @Schema(type = "string", allowableValues = {"relevance", "price,asc", "price,desc", "publishedAt,desc", "rating,desc", "title,asc"})) @RequestParam(name = "sort", defaultValue = "relevance") @Pattern(regexp = "^(relevance|price,asc|price,desc|publishedAt,desc|rating,desc|title,asc)$") String sort,
            @RequestParam(name = "includeFacets", defaultValue = "false") boolean includeFacets,
            @Parameter(description = "Zero-based page index.") @RequestParam(name = "page", defaultValue = "0") @Min(0) int page,
            @Parameter(description = "Page size.") @RequestParam(name = "size", defaultValue = "20") @Min(1) @Max(100) int size,
            @Parameter(hidden = true) @Caller(Caller.Mode.OPTIONAL) CallerPrincipal caller) {
        SearchBooksResponse result = search.search(BookQueries.of(q, categoryId, authorId, publisherId, language, format, minPrice, maxPrice, availability, null, sort), includeFacets, Paging.of(page, size), caller);
        return ResponseEntity.ok()
                .body(result);
    }

    @Operation(operationId = "suggestSearchTerms",
            summary = "Suggest search terms",
            description = """
                **Access:** Public / Guest.
                """,
            security = {@SecurityRequirement(name = "bearerAuth"), @SecurityRequirement(name = "guestToken")})
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = "application/json", schema = @Schema(implementation = SuggestionResponse.class))),
            @ApiResponse(responseCode = "400", description = "Syntax or field validation failed (`VALIDATION_FAILED`, `MALFORMED_REQUEST`). `details[]` lists each field.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "503", description = "`SEARCH_UNAVAILABLE`: Search index unavailable. Clients may fall back to GET /books.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @GetMapping(path = "/search/suggestions", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<SuggestionResponse> suggestSearchTerms(
            @RequestParam(name = "q") @Size(min = 2, max = 100) String q,
            @RequestParam(name = "limit", defaultValue = "5") @Min(1) @Max(10) int limit) {
        SuggestionResponse result = search.suggestions(q, limit);
        return ResponseEntity.ok()
                .body(result);
    }

    @Operation(operationId = "getSearchFilters",
            summary = "Get search filters",
            description = """
                **Access:** Public / Guest.
                """,
            security = {@SecurityRequirement(name = "bearerAuth"), @SecurityRequirement(name = "guestToken")})
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = "application/json", schema = @Schema(implementation = FilterOptionsResponse.class))),
            @ApiResponse(responseCode = "400", description = "Syntax or field validation failed (`VALIDATION_FAILED`, `MALFORMED_REQUEST`). `details[]` lists each field.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @GetMapping(path = "/search/filters", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<FilterOptionsResponse> getSearchFilters(
            @Parameter(description = "Narrow the options to one category.") @RequestParam(name = "categoryId", required = false) UUID categoryId) {
        FilterOptionsResponse result = search.filters(categoryId);
        return ResponseEntity.ok()
                .body(result);
    }
}
