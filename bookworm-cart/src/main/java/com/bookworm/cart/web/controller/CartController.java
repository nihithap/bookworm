package com.bookworm.cart.web.controller;

import com.bookworm.api.model.AddCartItemRequest;
import com.bookworm.api.model.CartResponse;
import com.bookworm.api.model.CartSummaryResponse;
import com.bookworm.api.model.ErrorResponse;
import com.bookworm.api.model.MergeCartRequest;
import com.bookworm.api.model.UpdateCartItemRequest;
import com.bookworm.cart.application.service.CartService;
import com.bookworm.common.security.CallerPrincipal;
import com.bookworm.platform.web.Caller;
import com.bookworm.platform.web.ETags;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Guest and member shopping cart (header cart badge).
 *
 * <p>Operations CR1, CR2, CR3, CR6, CR4, CR5, CR7, CR8 of {@code openapi.yaml}. Role checks for staff-only operations are made here; ownership checks are made by the service.
 */
@RestController
@RequestMapping("/api/v1")
@Validated
@RequiredArgsConstructor
@Tag(name = "Cart")
public class CartController {

    private final CartService cart;

    @Operation(operationId = "getCart",
            summary = "Get cart",
            description = """
                **Access:** Guest.
                """,
            security = {@SecurityRequirement(name = "bearerAuth"), @SecurityRequirement(name = "guestToken")})
    @Parameter(name = "X-Store-Id", in = ParameterIn.HEADER, description = "Store to use. Defaults to the platform default store.", schema = @Schema(type = "string", format = "uuid"))
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK", headers = {@Header(name = "ETag", description = "Resource `version` as a quoted string, for use in `If-Match`.")}, content = @Content(mediaType = "application/json", schema = @Schema(implementation = CartResponse.class))),
            @ApiResponse(responseCode = "401", description = "`CART_GUEST_SESSION_INVALID`: Guest token is unknown, expired or converted. `UNAUTHENTICATED`: Missing, invalid or expired token.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @GetMapping(path = "/cart", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<CartResponse> getCart(
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER_OR_GUEST) CallerPrincipal caller) {
        CartResponse result = cart.get(caller);
        return ResponseEntity.ok()
                .eTag(ETags.of(result.version()))
                .body(result);
    }

    @Operation(operationId = "getCartSummary",
            summary = "Get cart summary",
            description = """
                **Access:** Guest.
                """,
            security = {@SecurityRequirement(name = "bearerAuth"), @SecurityRequirement(name = "guestToken")})
    @Parameter(name = "X-Store-Id", in = ParameterIn.HEADER, description = "Store to use. Defaults to the platform default store.", schema = @Schema(type = "string", format = "uuid"))
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = "application/json", schema = @Schema(implementation = CartSummaryResponse.class))),
            @ApiResponse(responseCode = "401", description = "`CART_GUEST_SESSION_INVALID`: Guest token is unknown, expired or converted. `UNAUTHENTICATED`: Missing, invalid or expired token.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @GetMapping(path = "/cart/summary", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<CartSummaryResponse> getCartSummary(
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER_OR_GUEST) CallerPrincipal caller) {
        CartSummaryResponse result = cart.summary(caller);
        return ResponseEntity.ok()
                .body(result);
    }

    @Operation(operationId = "addCartItem",
            summary = "Add cart item",
            description = """
                **Access:** Guest.
                """,
            security = {@SecurityRequirement(name = "bearerAuth"), @SecurityRequirement(name = "guestToken")})
    @Parameter(name = "X-Store-Id", in = ParameterIn.HEADER, description = "Store to use. Defaults to the platform default store.", schema = @Schema(type = "string", format = "uuid"))
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "New cart line added.", headers = {@Header(name = "Location", description = "URI of the created resource."), @Header(name = "ETag", description = "Resource `version` as a quoted string, for use in `If-Match`.")}, content = @Content(mediaType = "application/json", schema = @Schema(implementation = CartResponse.class))),
            @ApiResponse(responseCode = "200", description = "Quantity of an existing line increased.", headers = {@Header(name = "ETag", description = "Resource `version` as a quoted string, for use in `If-Match`.")}, content = @Content(mediaType = "application/json", schema = @Schema(implementation = CartResponse.class))),
            @ApiResponse(responseCode = "400", description = "Syntax or field validation failed (`VALIDATION_FAILED`, `MALFORMED_REQUEST`). `details[]` lists each field.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "`CART_LOCKED`: Cart is in an open checkout. Cancel or finish the checkout first.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "422", description = "`CART_EDITION_NOT_FOUND`: Edition does not exist or is not visible. `CART_EDITION_UNAVAILABLE`: Edition is out of stock, discontinued or unpublished. `CART_QUANTITY_LIMIT_EXCEEDED`: Over the per-line maximum. `CART_LINE_LIMIT_REACHED`: More than 50 distinct lines. `CART_DIGITAL_QUANTITY_INVALID`: eBook quantity must be 1.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @PostMapping(path = "/cart/items", produces = MediaType.APPLICATION_JSON_VALUE, consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<CartResponse> addCartItem(
            @Valid @RequestBody AddCartItemRequest body,
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER_OR_GUEST) CallerPrincipal caller) {
        CartResponse result = cart.addItem(caller, body);
        return ResponseEntity.created(URI.create("/api/v1/cart"))
                .eTag(ETags.of(result.version()))
                .body(result);
    }

    @Operation(operationId = "clearCart",
            summary = "Clear cart",
            description = """
                **Access:** Guest.
                """,
            security = {@SecurityRequirement(name = "bearerAuth"), @SecurityRequirement(name = "guestToken")})
    @Parameter(name = "X-Store-Id", in = ParameterIn.HEADER, description = "Store to use. Defaults to the platform default store.", schema = @Schema(type = "string", format = "uuid"))
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "No Content", content = @Content),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "`CART_LOCKED`: Cart is in an open checkout. Cancel or finish the checkout first.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @DeleteMapping(path = "/cart/items", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Void> clearCart(
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER_OR_GUEST) CallerPrincipal caller) {
        cart.clear(caller);
        return ResponseEntity.noContent().build();
    }

    @Operation(operationId = "updateCartItem",
            summary = "Update cart item",
            description = """
                **Access:** Guest.
                """,
            security = {@SecurityRequirement(name = "bearerAuth"), @SecurityRequirement(name = "guestToken")})
    @Parameter(name = "X-Store-Id", in = ParameterIn.HEADER, description = "Store to use. Defaults to the platform default store.", schema = @Schema(type = "string", format = "uuid"))
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK", headers = {@Header(name = "ETag", description = "Resource `version` as a quoted string, for use in `If-Match`.")}, content = @Content(mediaType = "application/json", schema = @Schema(implementation = CartResponse.class))),
            @ApiResponse(responseCode = "400", description = "Syntax or field validation failed (`VALIDATION_FAILED`, `MALFORMED_REQUEST`). `details[]` lists each field.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "The resource does not exist, is soft-deleted, or is not visible to the caller (`RESOURCE_NOT_FOUND`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "`CART_LOCKED`: Cart is in an open checkout. Cancel or finish the checkout first.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "422", description = "`CART_QUANTITY_LIMIT_EXCEEDED`: Over the per-line maximum. `CART_DIGITAL_QUANTITY_INVALID`: eBook quantity must be 1. `CART_EDITION_UNAVAILABLE`: Edition is out of stock, discontinued or unpublished.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @PatchMapping(path = "/cart/items/{itemId}", produces = MediaType.APPLICATION_JSON_VALUE, consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<CartResponse> updateCartItem(
            @Parameter(description = "Identifier from the URI.") @PathVariable("itemId") UUID itemId,
            @Valid @RequestBody UpdateCartItemRequest body,
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER_OR_GUEST) CallerPrincipal caller) {
        CartResponse result = cart.updateItem(caller, itemId, body);
        return ResponseEntity.ok()
                .eTag(ETags.of(result.version()))
                .body(result);
    }

    @Operation(operationId = "removeCartItem",
            summary = "Remove cart item",
            description = """
                **Access:** Guest.
                """,
            security = {@SecurityRequirement(name = "bearerAuth"), @SecurityRequirement(name = "guestToken")})
    @Parameter(name = "X-Store-Id", in = ParameterIn.HEADER, description = "Store to use. Defaults to the platform default store.", schema = @Schema(type = "string", format = "uuid"))
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK", headers = {@Header(name = "ETag", description = "Resource `version` as a quoted string, for use in `If-Match`.")}, content = @Content(mediaType = "application/json", schema = @Schema(implementation = CartResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "The resource does not exist, is soft-deleted, or is not visible to the caller (`RESOURCE_NOT_FOUND`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "`CART_LOCKED`: Cart is in an open checkout. Cancel or finish the checkout first.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @DeleteMapping(path = "/cart/items/{itemId}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<CartResponse> removeCartItem(
            @Parameter(description = "Identifier from the URI.") @PathVariable("itemId") UUID itemId,
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER_OR_GUEST) CallerPrincipal caller) {
        CartResponse result = cart.removeItem(caller, itemId);
        return ResponseEntity.ok()
                .eTag(ETags.of(result.version()))
                .body(result);
    }

    @Operation(operationId = "mergeCart",
            summary = "Merge cart",
            description = """
                **Access:** Member.
                """,
            security = {@SecurityRequirement(name = "bearerAuth")})
    @Parameter(name = "X-Store-Id", in = ParameterIn.HEADER, description = "Store to use. Defaults to the platform default store.", schema = @Schema(type = "string", format = "uuid"))
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK", headers = {@Header(name = "ETag", description = "Resource `version` as a quoted string, for use in `If-Match`.")}, content = @Content(mediaType = "application/json", schema = @Schema(implementation = CartResponse.class))),
            @ApiResponse(responseCode = "400", description = "Syntax or field validation failed (`VALIDATION_FAILED`, `MALFORMED_REQUEST`). `details[]` lists each field.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "422", description = "`CART_MERGE_SOURCE_INVALID`: Guest session cannot be merged (unknown, already merged or empty).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @PostMapping(path = "/cart/merge", produces = MediaType.APPLICATION_JSON_VALUE, consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<CartResponse> mergeCart(
            @Valid @RequestBody MergeCartRequest body,
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER) CallerPrincipal caller) {
        CartResponse result = cart.merge(caller, body);
        return ResponseEntity.ok()
                .eTag(ETags.of(result.version()))
                .body(result);
    }

    @Operation(operationId = "refreshCartPrices",
            summary = "Refresh cart prices",
            description = """
                **Access:** Guest.
                """,
            security = {@SecurityRequirement(name = "bearerAuth"), @SecurityRequirement(name = "guestToken")})
    @Parameter(name = "X-Store-Id", in = ParameterIn.HEADER, description = "Store to use. Defaults to the platform default store.", schema = @Schema(type = "string", format = "uuid"))
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK", headers = {@Header(name = "ETag", description = "Resource `version` as a quoted string, for use in `If-Match`.")}, content = @Content(mediaType = "application/json", schema = @Schema(implementation = CartResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "`CART_LOCKED`: Cart is in an open checkout. Cancel or finish the checkout first.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @PostMapping(path = "/cart/refresh-prices", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<CartResponse> refreshCartPrices(
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER_OR_GUEST) CallerPrincipal caller) {
        CartResponse result = cart.refreshPrices(caller);
        return ResponseEntity.ok()
                .eTag(ETags.of(result.version()))
                .body(result);
    }
}
