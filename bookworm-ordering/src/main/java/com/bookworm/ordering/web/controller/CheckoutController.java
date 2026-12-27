package com.bookworm.ordering.web.controller;

import com.bookworm.api.model.ApplyCouponRequest;
import com.bookworm.api.model.CheckoutSessionResponse;
import com.bookworm.api.model.ErrorResponse;
import com.bookworm.api.model.OrderResponse;
import com.bookworm.api.model.PlaceOrderRequest;
import com.bookworm.api.model.RedeemGiftPointsRequest;
import com.bookworm.api.model.SelectShippingMethodRequest;
import com.bookworm.api.model.SetShippingAddressRequest;
import com.bookworm.common.security.CallerPrincipal;
import com.bookworm.ordering.application.service.CheckoutService;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Checkout sessions: address, shipping method, coupon, gift points and place order.
 *
 * <p>Operations CK1, CK2, CK10, CK3, CK4, CK5, CK6, CK7, CK8, CK9 of {@code openapi.yaml}. Role checks for staff-only operations are made here; ownership checks are made by the service.
 */
@RestController
@RequestMapping("/api/v1")
@Validated
@RequiredArgsConstructor
@Tag(name = "Checkout")
public class CheckoutController {

    private final CheckoutService checkout;

    @Operation(operationId = "createCheckoutSession",
            summary = "Create checkout session",
            description = """
                **Access:** Member.
                """,
            security = {@SecurityRequirement(name = "bearerAuth")})
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "New checkout session created.", headers = {@Header(name = "Location", description = "URI of the created resource."), @Header(name = "ETag", description = "Resource `version` as a quoted string, for use in `If-Match`.")}, content = @Content(mediaType = "application/json", schema = @Schema(implementation = CheckoutSessionResponse.class))),
            @ApiResponse(responseCode = "200", description = "The open checkout session already existed and is returned.", headers = {@Header(name = "ETag", description = "Resource `version` as a quoted string, for use in `If-Match`.")}, content = @Content(mediaType = "application/json", schema = @Schema(implementation = CheckoutSessionResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "`CHECKOUT_PRICE_CHANGED`: A price changed since the cart snapshot. Call POST /cart/refresh-prices and start again.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "422", description = "`CHECKOUT_CART_EMPTY`: Active cart has no lines. `CHECKOUT_ITEMS_UNAVAILABLE`: Cart contains unavailable editions.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @PostMapping(path = "/checkout-sessions", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<CheckoutSessionResponse> createCheckoutSession(
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER) CallerPrincipal caller) {
        CheckoutSessionResponse result = checkout.create(caller);
        return ResponseEntity.created(URI.create("/api/v1/checkout-sessions/" + result.id()))
                .eTag(ETags.of(result.version()))
                .body(result);
    }

    @Operation(operationId = "getCheckoutSession",
            summary = "Get checkout session",
            description = """
                **Access:** Member (owner).
                """,
            security = {@SecurityRequirement(name = "bearerAuth")})
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK", headers = {@Header(name = "ETag", description = "Resource `version` as a quoted string, for use in `If-Match`.")}, content = @Content(mediaType = "application/json", schema = @Schema(implementation = CheckoutSessionResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "The resource does not exist, is soft-deleted, or is not visible to the caller (`RESOURCE_NOT_FOUND`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @GetMapping(path = "/checkout-sessions/{sessionId}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<CheckoutSessionResponse> getCheckoutSession(
            @Parameter(description = "Identifier from the URI.") @PathVariable("sessionId") UUID sessionId,
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER) CallerPrincipal caller) {
        CheckoutSessionResponse result = checkout.get(caller, sessionId);
        return ResponseEntity.ok()
                .eTag(ETags.of(result.version()))
                .body(result);
    }

    @Operation(operationId = "cancelCheckoutSession",
            summary = "Cancel checkout session",
            description = """
                **Access:** Member (owner).
                """,
            security = {@SecurityRequirement(name = "bearerAuth")})
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "No Content", content = @Content),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "The resource does not exist, is soft-deleted, or is not visible to the caller (`RESOURCE_NOT_FOUND`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "`CHECKOUT_INVALID_STATE`: Action not allowed in the session's status (for example already PLACED).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @DeleteMapping(path = "/checkout-sessions/{sessionId}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Void> cancelCheckoutSession(
            @Parameter(description = "Identifier from the URI.") @PathVariable("sessionId") UUID sessionId,
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER) CallerPrincipal caller) {
        checkout.cancel(caller, sessionId);
        return ResponseEntity.noContent().build();
    }

    @Operation(operationId = "setCheckoutShippingAddress",
            summary = "Set checkout shipping address",
            description = """
                **Access:** Member (owner).
                """,
            security = {@SecurityRequirement(name = "bearerAuth")})
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK", headers = {@Header(name = "ETag", description = "Resource `version` as a quoted string, for use in `If-Match`.")}, content = @Content(mediaType = "application/json", schema = @Schema(implementation = CheckoutSessionResponse.class))),
            @ApiResponse(responseCode = "400", description = "Syntax or field validation failed (`VALIDATION_FAILED`, `MALFORMED_REQUEST`). `details[]` lists each field.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "The resource does not exist, is soft-deleted, or is not visible to the caller (`RESOURCE_NOT_FOUND`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "`CHECKOUT_EXPIRED`: Session expired. Start a new one. `CHECKOUT_INVALID_STATE`: Action not allowed in the session's status (for example already PLACED).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "422", description = "`CHECKOUT_ADDRESS_NOT_FOUND`: Address not found for this member. `CHECKOUT_NOT_SERVICEABLE`: No shipping zone covers the pincode. `CHECKOUT_SHIPPING_NOT_REQUIRED`: Digital-only checkout.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @PutMapping(path = "/checkout-sessions/{sessionId}/shipping-address", produces = MediaType.APPLICATION_JSON_VALUE, consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<CheckoutSessionResponse> setCheckoutShippingAddress(
            @Parameter(description = "Identifier from the URI.") @PathVariable("sessionId") UUID sessionId,
            @Valid @RequestBody SetShippingAddressRequest body,
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER) CallerPrincipal caller) {
        CheckoutSessionResponse result = checkout.setShippingAddress(caller, sessionId, body);
        return ResponseEntity.ok()
                .eTag(ETags.of(result.version()))
                .body(result);
    }

    @Operation(operationId = "selectCheckoutShippingMethod",
            summary = "Select checkout shipping method",
            description = """
                **Access:** Member (owner).
                """,
            security = {@SecurityRequirement(name = "bearerAuth")})
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK", headers = {@Header(name = "ETag", description = "Resource `version` as a quoted string, for use in `If-Match`.")}, content = @Content(mediaType = "application/json", schema = @Schema(implementation = CheckoutSessionResponse.class))),
            @ApiResponse(responseCode = "400", description = "Syntax or field validation failed (`VALIDATION_FAILED`, `MALFORMED_REQUEST`). `details[]` lists each field.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "The resource does not exist, is soft-deleted, or is not visible to the caller (`RESOURCE_NOT_FOUND`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "`CHECKOUT_EXPIRED`: Session expired. Start a new one. `CHECKOUT_INVALID_STATE`: Action not allowed in the session's status (for example already PLACED).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "422", description = "`CHECKOUT_ADDRESS_REQUIRED`: Select an address before the method. `CHECKOUT_SHIPPING_METHOD_UNAVAILABLE`: Method not offered for this address or weight. `CHECKOUT_SHIPPING_NOT_REQUIRED`: Digital-only checkout.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @PutMapping(path = "/checkout-sessions/{sessionId}/shipping-method", produces = MediaType.APPLICATION_JSON_VALUE, consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<CheckoutSessionResponse> selectCheckoutShippingMethod(
            @Parameter(description = "Identifier from the URI.") @PathVariable("sessionId") UUID sessionId,
            @Valid @RequestBody SelectShippingMethodRequest body,
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER) CallerPrincipal caller) {
        CheckoutSessionResponse result = checkout.selectShippingMethod(caller, sessionId, body);
        return ResponseEntity.ok()
                .eTag(ETags.of(result.version()))
                .body(result);
    }

    @Operation(operationId = "applyCheckoutCoupon",
            summary = "Apply checkout coupon",
            description = """
                **Access:** Member (owner).
                """,
            security = {@SecurityRequirement(name = "bearerAuth")})
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK", headers = {@Header(name = "ETag", description = "Resource `version` as a quoted string, for use in `If-Match`.")}, content = @Content(mediaType = "application/json", schema = @Schema(implementation = CheckoutSessionResponse.class))),
            @ApiResponse(responseCode = "400", description = "Syntax or field validation failed (`VALIDATION_FAILED`, `MALFORMED_REQUEST`). `details[]` lists each field.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "`RESOURCE_NOT_FOUND`: The resource does not exist, is soft-deleted, or is not visible to the caller. `COUPON_NOT_FOUND`: No coupon with this code, or it is not visible to the member.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "`CHECKOUT_EXPIRED`: Session expired. Start a new one. `CHECKOUT_INVALID_STATE`: Action not allowed in the session's status (for example already PLACED).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "422", description = "`COUPON_NOT_ACTIVE`: Coupon is DRAFT or INACTIVE. `COUPON_NOT_YET_VALID`: Current time is before validFrom. `COUPON_EXPIRED`: Current time is after validTo. `COUPON_USAGE_LIMIT_REACHED`: The global usage limit is used up. `COUPON_MEMBER_LIMIT_REACHED`: The member reached perMemberUsageLimit. `COUPON_MIN_ORDER_NOT_MET`: Eligible subtotal is below minOrderAmount. details carries the shortfall. `COUPON_NOT_APPLICABLE`: No cart line belongs to the coupon's categories, the coupon is for another store, or the currency differs. `COUPON_ALREADY_APPLIED`: The session already has a coupon. Remove it first (CK6).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @PutMapping(path = "/checkout-sessions/{sessionId}/coupon", produces = MediaType.APPLICATION_JSON_VALUE, consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<CheckoutSessionResponse> applyCheckoutCoupon(
            @Parameter(description = "Identifier from the URI.") @PathVariable("sessionId") UUID sessionId,
            @Valid @RequestBody ApplyCouponRequest body,
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER) CallerPrincipal caller) {
        CheckoutSessionResponse result = checkout.applyCoupon(caller, sessionId, body);
        return ResponseEntity.ok()
                .eTag(ETags.of(result.version()))
                .body(result);
    }

    @Operation(operationId = "removeCheckoutCoupon",
            summary = "Remove checkout coupon",
            description = """
                **Access:** Member (owner).
                """,
            security = {@SecurityRequirement(name = "bearerAuth")})
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK", headers = {@Header(name = "ETag", description = "Resource `version` as a quoted string, for use in `If-Match`.")}, content = @Content(mediaType = "application/json", schema = @Schema(implementation = CheckoutSessionResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "The resource does not exist, is soft-deleted, or is not visible to the caller (`RESOURCE_NOT_FOUND`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "`CHECKOUT_INVALID_STATE`: Action not allowed in the session's status (for example already PLACED).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @DeleteMapping(path = "/checkout-sessions/{sessionId}/coupon", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<CheckoutSessionResponse> removeCheckoutCoupon(
            @Parameter(description = "Identifier from the URI.") @PathVariable("sessionId") UUID sessionId,
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER) CallerPrincipal caller) {
        CheckoutSessionResponse result = checkout.removeCoupon(caller, sessionId);
        return ResponseEntity.ok()
                .eTag(ETags.of(result.version()))
                .body(result);
    }

    @Operation(operationId = "redeemCheckoutGiftPoints",
            summary = "Redeem checkout gift points",
            description = """
                **Access:** Member (owner).
                """,
            security = {@SecurityRequirement(name = "bearerAuth")})
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK", headers = {@Header(name = "ETag", description = "Resource `version` as a quoted string, for use in `If-Match`.")}, content = @Content(mediaType = "application/json", schema = @Schema(implementation = CheckoutSessionResponse.class))),
            @ApiResponse(responseCode = "400", description = "Syntax or field validation failed (`VALIDATION_FAILED`, `MALFORMED_REQUEST`). `details[]` lists each field.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "The resource does not exist, is soft-deleted, or is not visible to the caller (`RESOURCE_NOT_FOUND`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "`CHECKOUT_INVALID_STATE`: Action not allowed in the session's status (for example already PLACED).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "422", description = "`GIFT_POINTS_INSUFFICIENT`: Not enough available points. Used by CK7, CK9 and GP3. `GIFT_POINTS_EXCEED_ORDER_TOTAL`: Points are worth more than the payable total.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @PutMapping(path = "/checkout-sessions/{sessionId}/gift-points", produces = MediaType.APPLICATION_JSON_VALUE, consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<CheckoutSessionResponse> redeemCheckoutGiftPoints(
            @Parameter(description = "Identifier from the URI.") @PathVariable("sessionId") UUID sessionId,
            @Valid @RequestBody RedeemGiftPointsRequest body,
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER) CallerPrincipal caller) {
        CheckoutSessionResponse result = checkout.redeemGiftPoints(caller, sessionId, body);
        return ResponseEntity.ok()
                .eTag(ETags.of(result.version()))
                .body(result);
    }

    @Operation(operationId = "removeCheckoutGiftPoints",
            summary = "Remove checkout gift points",
            description = """
                **Access:** Member (owner).
                """,
            security = {@SecurityRequirement(name = "bearerAuth")})
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK", headers = {@Header(name = "ETag", description = "Resource `version` as a quoted string, for use in `If-Match`.")}, content = @Content(mediaType = "application/json", schema = @Schema(implementation = CheckoutSessionResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "The resource does not exist, is soft-deleted, or is not visible to the caller (`RESOURCE_NOT_FOUND`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "`CHECKOUT_INVALID_STATE`: Action not allowed in the session's status (for example already PLACED).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @DeleteMapping(path = "/checkout-sessions/{sessionId}/gift-points", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<CheckoutSessionResponse> removeCheckoutGiftPoints(
            @Parameter(description = "Identifier from the URI.") @PathVariable("sessionId") UUID sessionId,
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER) CallerPrincipal caller) {
        CheckoutSessionResponse result = checkout.removeGiftPoints(caller, sessionId);
        return ResponseEntity.ok()
                .eTag(ETags.of(result.version()))
                .body(result);
    }

    @Operation(operationId = "placeOrder",
            summary = "Place order",
            description = """
                **Access:** Member (owner).

                Send a new `Idempotency-Key` (UUID) per logical operation. A replay returns the original result.
                """,
            security = {@SecurityRequirement(name = "bearerAuth")})
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Created", headers = {@Header(name = "Location", description = "URI of the created resource."), @Header(name = "ETag", description = "Resource `version` as a quoted string, for use in `If-Match`.")}, content = @Content(mediaType = "application/json", schema = @Schema(implementation = OrderResponse.class))),
            @ApiResponse(responseCode = "400", description = "Syntax or field validation failed (`VALIDATION_FAILED`, `MALFORMED_REQUEST`). `details[]` lists each field.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "`RESOURCE_NOT_FOUND`: The resource does not exist, is soft-deleted, or is not visible to the caller. `COUPON_NOT_FOUND`: No coupon with this code, or it is not visible to the member.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "`CHECKOUT_EXPIRED`: Session expired. Start a new one. `CHECKOUT_INVALID_STATE`: Action not allowed in the session's status (for example already PLACED). `CHECKOUT_PRICE_CHANGED`: A price changed since the cart snapshot. Call POST /cart/refresh-prices and start again. `CHECKOUT_STOCK_UNAVAILABLE`: An edition became unavailable. details lists the editions.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "422", description = "`CHECKOUT_INCOMPLETE`: Address or shipping method missing for physical items. `COUPON_NOT_ACTIVE`: Coupon is DRAFT or INACTIVE. `COUPON_NOT_YET_VALID`: Current time is before validFrom. `COUPON_EXPIRED`: Current time is after validTo. `COUPON_USAGE_LIMIT_REACHED`: The global usage limit is used up. `COUPON_MEMBER_LIMIT_REACHED`: The member reached perMemberUsageLimit. `COUPON_MIN_ORDER_NOT_MET`: Eligible subtotal is below minOrderAmount. details carries the shortfall. `COUPON_NOT_APPLICABLE`: No cart line belongs to the coupon's categories, the coupon is for another store, or the currency differs. `COUPON_ALREADY_APPLIED`: The session already has a coupon. Remove it first (CK6). `GIFT_POINTS_INSUFFICIENT`: Not enough available points. Used by CK7, CK9 and GP3. `IDEMPOTENCY_KEY_REUSED`: Same Idempotency-Key with a different body.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "428", description = "`If-Match` or `Idempotency-Key` header is missing (`PRECONDITION_REQUIRED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @PostMapping(path = "/checkout-sessions/{sessionId}/place-order", produces = MediaType.APPLICATION_JSON_VALUE, consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<OrderResponse> placeOrder(
            @Parameter(description = "Identifier from the URI.") @PathVariable("sessionId") UUID sessionId,
            @Parameter(description = "Unique key per logical operation. A replay returns the original result. The same key with a different body returns 422 `IDEMPOTENCY_KEY_REUSED`.") @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody PlaceOrderRequest body,
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER) CallerPrincipal caller) {
        OrderResponse result = checkout.placeOrder(caller, sessionId, body);
        return ResponseEntity.created(URI.create("/api/v1/orders/" + result.id()))
                .eTag(ETags.of(result.version()))
                .body(result);
    }
}
