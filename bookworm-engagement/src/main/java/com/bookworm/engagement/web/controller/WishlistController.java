package com.bookworm.engagement.web.controller;

import com.bookworm.api.model.AddWishlistItemRequest;
import com.bookworm.api.model.CartResponse;
import com.bookworm.api.model.ErrorResponse;
import com.bookworm.api.model.MoveToCartRequest;
import com.bookworm.api.model.WishlistItemResponse;
import com.bookworm.api.model.WishlistResponse;
import com.bookworm.common.security.CallerPrincipal;
import com.bookworm.engagement.application.service.WishlistService;
import com.bookworm.platform.web.Caller;
import com.bookworm.platform.web.ETags;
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
import java.net.URI;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Member wishlist ("My Wishlist").
 *
 * <p>Operations WL1, WL2, WL5, WL3, WL4 of {@code openapi.yaml}. Role checks for staff-only operations are made here; ownership checks are made by the service.
 */
@RestController
@RequestMapping("/api/v1")
@Validated
@RequiredArgsConstructor
@Tag(name = "Wishlist")
public class WishlistController {

    private final WishlistService wishlist;

    @Operation(operationId = "getWishlist",
            summary = "Get wishlist",
            description = """
                **Access:** Member.
                """,
            security = {@SecurityRequirement(name = "bearerAuth")})
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = "application/json", schema = @Schema(implementation = WishlistResponse.class))),
            @ApiResponse(responseCode = "400", description = "Syntax or field validation failed (`VALIDATION_FAILED`, `MALFORMED_REQUEST`). `details[]` lists each field.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @GetMapping(path = "/wishlist", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<WishlistResponse> getWishlist(
            @Parameter(description = "Sort order.", schema = @Schema(type = "string", allowableValues = {"addedAt,desc", "addedAt,asc"})) @RequestParam(name = "sort", defaultValue = "addedAt,desc") @Pattern(regexp = "^(addedAt,desc|addedAt,asc)$") String sort,
            @Parameter(description = "Zero-based page index.") @RequestParam(name = "page", defaultValue = "0") @Min(0) int page,
            @Parameter(description = "Page size.") @RequestParam(name = "size", defaultValue = "20") @Min(1) @Max(100) int size,
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER) CallerPrincipal caller) {
        WishlistResponse result = wishlist.get(caller, sort, page, size);
        return ResponseEntity.ok()
                .body(result);
    }

    @Operation(operationId = "addWishlistItem",
            summary = "Add wishlist item",
            description = """
                **Access:** Member.
                """,
            security = {@SecurityRequirement(name = "bearerAuth")})
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Created", headers = {@Header(name = "Location", description = "URI of the created resource.")}, content = @Content(mediaType = "application/json", schema = @Schema(implementation = WishlistItemResponse.class))),
            @ApiResponse(responseCode = "400", description = "Syntax or field validation failed (`VALIDATION_FAILED`, `MALFORMED_REQUEST`). `details[]` lists each field.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "`WISHLIST_ITEM_ALREADY_EXISTS`: Book is already in the wishlist. The response details carries the existing item id.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "422", description = "`WISHLIST_BOOK_NOT_AVAILABLE`: Book is unknown, unpublished or not visible to the member. `WISHLIST_LIMIT_REACHED`: Maximum 200 items.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @PostMapping(path = "/wishlist/items", produces = MediaType.APPLICATION_JSON_VALUE, consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<WishlistItemResponse> addWishlistItem(
            @Valid @RequestBody AddWishlistItemRequest body,
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER) CallerPrincipal caller) {
        WishlistItemResponse result = wishlist.add(body, caller);
        return ResponseEntity.created(URI.create("/api/v1/wishlist"))
                .body(result);
    }

    @Operation(operationId = "clearWishlist",
            summary = "Clear wishlist",
            description = """
                **Access:** Member.
                """,
            security = {@SecurityRequirement(name = "bearerAuth")})
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "No Content", content = @Content),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @DeleteMapping(path = "/wishlist/items", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Void> clearWishlist(
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER) CallerPrincipal caller) {
        wishlist.clear(caller);
        return ResponseEntity.noContent().build();
    }

    @Operation(operationId = "removeWishlistItem",
            summary = "Remove wishlist item",
            description = """
                **Access:** Member.
                """,
            security = {@SecurityRequirement(name = "bearerAuth")})
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "No Content", content = @Content),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "The resource does not exist, is soft-deleted, or is not visible to the caller (`RESOURCE_NOT_FOUND`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @DeleteMapping(path = "/wishlist/items/{itemId}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Void> removeWishlistItem(
            @Parameter(description = "Identifier from the URI.") @PathVariable("itemId") UUID itemId,
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER) CallerPrincipal caller) {
        wishlist.remove(itemId, caller);
        return ResponseEntity.noContent().build();
    }

    @Operation(operationId = "moveWishlistItemToCart",
            summary = "Move wishlist item to cart",
            description = """
                **Access:** Member.
                """,
            security = {@SecurityRequirement(name = "bearerAuth")})
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK", headers = {@Header(name = "ETag", description = "Resource `version` as a quoted string, for use in `If-Match`.")}, content = @Content(mediaType = "application/json", schema = @Schema(implementation = CartResponse.class))),
            @ApiResponse(responseCode = "400", description = "Syntax or field validation failed (`VALIDATION_FAILED`, `MALFORMED_REQUEST`). `details[]` lists each field.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "The resource does not exist, is soft-deleted, or is not visible to the caller (`RESOURCE_NOT_FOUND`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "`CART_LOCKED`: Cart is in an open checkout. Cancel or finish the checkout first.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "422", description = "`CART_EDITION_NOT_FOUND`: Edition does not exist or is not visible. `CART_EDITION_UNAVAILABLE`: Edition is out of stock, discontinued or unpublished. `CART_QUANTITY_LIMIT_EXCEEDED`: Over the per-line maximum. `CART_LINE_LIMIT_REACHED`: More than 50 distinct lines. `CART_DIGITAL_QUANTITY_INVALID`: eBook quantity must be 1.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @PostMapping(path = "/wishlist/items/{itemId}/move-to-cart", produces = MediaType.APPLICATION_JSON_VALUE, consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<CartResponse> moveWishlistItemToCart(
            @Parameter(description = "Identifier from the URI.") @PathVariable("itemId") UUID itemId,
            @Valid @RequestBody MoveToCartRequest body,
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER) CallerPrincipal caller) {
        CartResponse result = wishlist.moveToCart(itemId, body, caller);
        return ResponseEntity.ok()
                .eTag(ETags.of(result.version()))
                .body(result);
    }
}
