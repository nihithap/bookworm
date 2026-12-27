package com.bookworm.catalog.web.controller;

import com.bookworm.api.model.ErrorResponse;
import com.bookworm.api.model.PageOfBookSummary;
import com.bookworm.api.model.PageOfPublisherResponse;
import com.bookworm.api.model.PublisherRequest;
import com.bookworm.api.model.PublisherResponse;
import com.bookworm.catalog.application.service.BookService;
import com.bookworm.catalog.application.service.PublisherService;
import com.bookworm.common.security.CallerPrincipal;
import com.bookworm.platform.web.Caller;
import com.bookworm.platform.web.ETags;
import com.bookworm.platform.web.Paging;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Publisher catalogue.
 *
 * <p>Operations PB1, PB3, PB2, PB4, PB5, PB6 of {@code openapi.yaml}. Role checks for staff-only operations are made here; ownership checks are made by the service.
 */
@RestController
@RequestMapping("/api/v1")
@Validated
@RequiredArgsConstructor
@Tag(name = "Publishers")
public class PublisherController {

    private static final Map<String, String> PUBLISHER_SORT =
            Map.of("name", "name", "createdAt", "createdAt");

    private final PublisherService publishers;
    private final BookService books;

    @Operation(operationId = "listPublishers",
            summary = "List publishers",
            description = """
                **Access:** Public.
                """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = "application/json", schema = @Schema(implementation = PageOfPublisherResponse.class))),
            @ApiResponse(responseCode = "400", description = "Syntax or field validation failed (`VALIDATION_FAILED`, `MALFORMED_REQUEST`). `details[]` lists each field.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @GetMapping(path = "/publishers", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<PageOfPublisherResponse> listPublishers(
            @Parameter(description = "Partial, case-insensitive match on the name.") @RequestParam(name = "q", required = false) @Size(min = 2, max = 100) String q,
            @Parameter(description = "Sort as `field,asc|desc`. Allowed fields: `name`, `createdAt`.") @RequestParam(name = "sort", defaultValue = "name") @Pattern(regexp = "^(name|createdAt)(,(asc|desc))?$") String sort,
            @Parameter(description = "Zero-based page index.") @RequestParam(name = "page", defaultValue = "0") @Min(0) int page,
            @Parameter(description = "Page size.") @RequestParam(name = "size", defaultValue = "20") @Min(1) @Max(100) int size) {
        PageOfPublisherResponse result = publishers.list(q, Paging.of(page, size, sort, PUBLISHER_SORT, Sort.by("name")));
        return ResponseEntity.ok()
                .body(result);
    }

    @Operation(operationId = "createPublisher",
            summary = "Create publisher",
            description = """
                **Access:** CATALOG_MANAGER.
                """,
            security = {@SecurityRequirement(name = "bearerAuth")})
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Created", headers = {@Header(name = "Location", description = "URI of the created resource."), @Header(name = "ETag", description = "Resource `version` as a quoted string, for use in `If-Match`.")}, content = @Content(mediaType = "application/json", schema = @Schema(implementation = PublisherResponse.class))),
            @ApiResponse(responseCode = "400", description = "Syntax or field validation failed (`VALIDATION_FAILED`, `MALFORMED_REQUEST`). `details[]` lists each field.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "Authenticated but not allowed: role, ownership or entitlement (`FORBIDDEN`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "`PUBLISHER_NAME_ALREADY_EXISTS`: Name already used. `PUBLISHER_SLUG_ALREADY_EXISTS`: Slug already used.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @PostMapping(path = "/publishers", produces = MediaType.APPLICATION_JSON_VALUE, consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<PublisherResponse> createPublisher(
            @Valid @RequestBody PublisherRequest body,
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER) CallerPrincipal caller) {
        caller.requireAnyRole("CATALOG_MANAGER");
        PublisherResponse result = publishers.create(body, caller);
        return ResponseEntity.created(URI.create("/api/v1/publishers/" + result.id()))
                .eTag(ETags.of(result.version()))
                .body(result);
    }

    @Operation(operationId = "getPublisher",
            summary = "Get publisher",
            description = """
                **Access:** Public.
                """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK", headers = {@Header(name = "ETag", description = "Resource `version` as a quoted string, for use in `If-Match`.")}, content = @Content(mediaType = "application/json", schema = @Schema(implementation = PublisherResponse.class))),
            @ApiResponse(responseCode = "404", description = "The resource does not exist, is soft-deleted, or is not visible to the caller (`RESOURCE_NOT_FOUND`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @GetMapping(path = "/publishers/{publisherId}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<PublisherResponse> getPublisher(
            @Parameter(description = "Identifier from the URI.") @PathVariable("publisherId") UUID publisherId) {
        PublisherResponse result = publishers.get(publisherId);
        return ResponseEntity.ok()
                .eTag(ETags.of(result.version()))
                .body(result);
    }

    @Operation(operationId = "updatePublisher",
            summary = "Update publisher",
            description = """
                **Access:** CATALOG_MANAGER.

                Send `If-Match` with the resource `version`. A missing header returns 428, a stale one returns 409 `VERSION_CONFLICT`.
                """,
            security = {@SecurityRequirement(name = "bearerAuth")})
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK", headers = {@Header(name = "ETag", description = "Resource `version` as a quoted string, for use in `If-Match`.")}, content = @Content(mediaType = "application/json", schema = @Schema(implementation = PublisherResponse.class))),
            @ApiResponse(responseCode = "400", description = "Syntax or field validation failed (`VALIDATION_FAILED`, `MALFORMED_REQUEST`). `details[]` lists each field.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "Authenticated but not allowed: role, ownership or entitlement (`FORBIDDEN`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "The resource does not exist, is soft-deleted, or is not visible to the caller (`RESOURCE_NOT_FOUND`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "`VERSION_CONFLICT`: If-Match version is stale (optimistic lock). `PUBLISHER_NAME_ALREADY_EXISTS`: Name already used. `PUBLISHER_SLUG_ALREADY_EXISTS`: Slug already used.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "428", description = "`If-Match` or `Idempotency-Key` header is missing (`PRECONDITION_REQUIRED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @PutMapping(path = "/publishers/{publisherId}", produces = MediaType.APPLICATION_JSON_VALUE, consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<PublisherResponse> updatePublisher(
            @Parameter(description = "Identifier from the URI.") @PathVariable("publisherId") UUID publisherId,
            @Parameter(description = "Current `version` of the resource, for example `\"3\"`. Missing: 428. Stale: 409 `VERSION_CONFLICT`.") @RequestHeader("If-Match") @Pattern(regexp = "^\"?[0-9]+\"?$") String ifMatch,
            @Valid @RequestBody PublisherRequest body,
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER) CallerPrincipal caller) {
        caller.requireAnyRole("CATALOG_MANAGER");
        PublisherResponse result = publishers.update(publisherId, body, ETags.parseIfMatch(ifMatch), caller);
        return ResponseEntity.ok()
                .eTag(ETags.of(result.version()))
                .body(result);
    }

    @Operation(operationId = "deletePublisher",
            summary = "Delete publisher",
            description = """
                **Access:** CATALOG_MANAGER.

                Send `If-Match` with the resource `version`. A missing header returns 428, a stale one returns 409 `VERSION_CONFLICT`.
                """,
            security = {@SecurityRequirement(name = "bearerAuth")})
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "No Content", content = @Content),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "Authenticated but not allowed: role, ownership or entitlement (`FORBIDDEN`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "The resource does not exist, is soft-deleted, or is not visible to the caller (`RESOURCE_NOT_FOUND`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "`VERSION_CONFLICT`: If-Match version is stale (optimistic lock). `PUBLISHER_HAS_BOOKS`: Publisher still has books.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "428", description = "`If-Match` or `Idempotency-Key` header is missing (`PRECONDITION_REQUIRED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @DeleteMapping(path = "/publishers/{publisherId}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Void> deletePublisher(
            @Parameter(description = "Identifier from the URI.") @PathVariable("publisherId") UUID publisherId,
            @Parameter(description = "Current `version` of the resource, for example `\"3\"`. Missing: 428. Stale: 409 `VERSION_CONFLICT`.") @RequestHeader("If-Match") @Pattern(regexp = "^\"?[0-9]+\"?$") String ifMatch,
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER) CallerPrincipal caller) {
        caller.requireAnyRole("CATALOG_MANAGER");
        publishers.delete(publisherId, ETags.parseIfMatch(ifMatch), caller);
        return ResponseEntity.noContent().build();
    }

    @Operation(operationId = "listPublisherBooks",
            summary = "List publisher books",
            description = """
                **Access:** Public.
                """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = "application/json", schema = @Schema(implementation = PageOfBookSummary.class))),
            @ApiResponse(responseCode = "400", description = "Syntax or field validation failed (`VALIDATION_FAILED`, `MALFORMED_REQUEST`). `details[]` lists each field.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "The resource does not exist, is soft-deleted, or is not visible to the caller (`RESOURCE_NOT_FOUND`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @GetMapping(path = "/publishers/{publisherId}/books", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<PageOfBookSummary> listPublisherBooks(
            @Parameter(description = "Identifier from the URI.") @PathVariable("publisherId") UUID publisherId,
            @Parameter(description = "Sort order.", schema = @Schema(type = "string", allowableValues = {"publishedAt,desc", "price,asc", "price,desc", "title,asc", "rating,desc"})) @RequestParam(name = "sort", defaultValue = "publishedAt,desc") @Pattern(regexp = "^(publishedAt,desc|price,asc|price,desc|title,asc|rating,desc)$") String sort,
            @Parameter(description = "Zero-based page index.") @RequestParam(name = "page", defaultValue = "0") @Min(0) int page,
            @Parameter(description = "Page size.") @RequestParam(name = "size", defaultValue = "20") @Min(1) @Max(100) int size,
            @Parameter(hidden = true) @Caller(Caller.Mode.OPTIONAL) CallerPrincipal caller) {
        PageOfBookSummary result = books.list(BookQueries.forPublisher(publisherId, sort), Paging.of(page, size), caller);
        return ResponseEntity.ok()
                .body(result);
    }
}
