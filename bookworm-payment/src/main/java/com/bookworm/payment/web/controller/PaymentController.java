package com.bookworm.payment.web.controller;

import com.bookworm.api.model.ConfirmPaymentRequest;
import com.bookworm.api.model.ErrorResponse;
import com.bookworm.api.model.InitiatePaymentRequest;
import com.bookworm.api.model.PaymentInitiationResponse;
import com.bookworm.api.model.PaymentMethodResponse;
import com.bookworm.api.model.PaymentResponse;
import com.bookworm.common.security.CallerPrincipal;
import com.bookworm.payment.application.service.PaymentService;
import com.bookworm.platform.web.Caller;
import com.bookworm.platform.web.ETags;
import com.bookworm.platform.web.WebhookBodies;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Payment methods, payment initiation and confirmation, gateway webhook.
 *
 * <p>Operations PY1, PY3, PY2, PY4, PY5, PY6, PY7 of {@code openapi.yaml}. Role checks for staff-only operations are made here; ownership checks are made by the service.
 */
@RestController
@RequestMapping("/api/v1")
@Validated
@RequiredArgsConstructor
@Tag(name = "Payments")
public class PaymentController {

    private final PaymentService payments;

    @Operation(operationId = "listPaymentMethods",
            summary = "List payment methods",
            description = """
                **Access:** Member.
                """,
            security = {@SecurityRequirement(name = "bearerAuth")})
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = "application/json", array = @ArraySchema(schema = @Schema(implementation = PaymentMethodResponse.class)))),
            @ApiResponse(responseCode = "400", description = "Syntax or field validation failed (`VALIDATION_FAILED`, `MALFORMED_REQUEST`). `details[]` lists each field.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "The resource does not exist, is soft-deleted, or is not visible to the caller (`RESOURCE_NOT_FOUND`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @GetMapping(path = "/payments/methods", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<List<PaymentMethodResponse>> listPaymentMethods(
            @RequestParam(name = "orderId") UUID orderId,
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER) CallerPrincipal caller) {
        List<PaymentMethodResponse> result = payments.methods(caller, orderId);
        return ResponseEntity.ok()
                .body(result);
    }

    @Operation(operationId = "listOrderPayments",
            summary = "List order payments",
            description = """
                **Access:** Member (owner), SUPPORT.
                """,
            security = {@SecurityRequirement(name = "bearerAuth")})
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = "application/json", array = @ArraySchema(schema = @Schema(implementation = PaymentResponse.class)))),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "The resource does not exist, is soft-deleted, or is not visible to the caller (`RESOURCE_NOT_FOUND`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @GetMapping(path = "/orders/{orderId}/payments", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<List<PaymentResponse>> listOrderPayments(
            @Parameter(description = "Identifier from the URI.") @PathVariable("orderId") UUID orderId,
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER) CallerPrincipal caller) {
        List<PaymentResponse> result = payments.listForOrder(caller, orderId);
        return ResponseEntity.ok()
                .body(result);
    }

    @Operation(operationId = "initiatePayment",
            summary = "Initiate payment",
            description = """
                **Access:** Member (owner).

                creates one payment per method used. With `walletAmount` it creates a `WALLET` payment (captured at once) and a second payment for the remainder. The order moves to `PAYMENT_PENDING` and then, once the total is captured, to `CONFIRMED`.

                with the same `Idempotency-Key` returns the original result. A new key after a failed payment starts a new attempt and the order returns from `PAYMENT_FAILED` to `PAYMENT_PENDING`.

                Send a new `Idempotency-Key` (UUID) per logical operation. A replay returns the original result.
                """,
            security = {@SecurityRequirement(name = "bearerAuth")})
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Created", headers = {@Header(name = "Location", description = "URI of the created resource.")}, content = @Content(mediaType = "application/json", schema = @Schema(implementation = PaymentInitiationResponse.class))),
            @ApiResponse(responseCode = "400", description = "Syntax or field validation failed (`VALIDATION_FAILED`, `MALFORMED_REQUEST`). `details[]` lists each field.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "The resource does not exist, is soft-deleted, or is not visible to the caller (`RESOURCE_NOT_FOUND`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "`PAYMENT_ORDER_NOT_PAYABLE`: Order status does not allow payment (only CREATED, PAYMENT_PENDING, PAYMENT_FAILED). `PAYMENT_ALREADY_IN_PROGRESS`: An unfinished payment already covers the amount due.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "422", description = "`PAYMENT_METHOD_NOT_ALLOWED`: Method disabled by store policy or order contents. `PAYMENT_WALLET_INSUFFICIENT_BALANCE`: Wallet available balance below walletAmount. `PAYMENT_WALLET_FROZEN`: Wallet status is FROZEN. `PAYMENT_WALLET_AMOUNT_INVALID`: walletAmount exceeds the amount due or conflicts with method. `IDEMPOTENCY_KEY_REUSED`: Same Idempotency-Key with a different body.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "428", description = "`If-Match` or `Idempotency-Key` header is missing (`PRECONDITION_REQUIRED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "502", description = "`PAYMENT_GATEWAY_UNAVAILABLE`: Gateway call failed or timed out. The payment is not created. Retry with the same key.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @PostMapping(path = "/orders/{orderId}/payments", produces = MediaType.APPLICATION_JSON_VALUE, consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<PaymentInitiationResponse> initiatePayment(
            @Parameter(description = "Identifier from the URI.") @PathVariable("orderId") UUID orderId,
            @Parameter(description = "Unique key per logical operation. A replay returns the original result. The same key with a different body returns 422 `IDEMPOTENCY_KEY_REUSED`.") @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody InitiatePaymentRequest body,
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER) CallerPrincipal caller) {
        PaymentInitiationResponse result = payments.initiate(caller, orderId, body, idempotencyKey.toString());
        return ResponseEntity.created(URI.create("/api/v1/payments/" + result.payments().get(0).id()))
                .body(result);
    }

    @Operation(operationId = "getPayment",
            summary = "Get payment",
            description = """
                **Access:** Member (owner), SUPPORT.
                """,
            security = {@SecurityRequirement(name = "bearerAuth")})
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK", headers = {@Header(name = "ETag", description = "Resource `version` as a quoted string, for use in `If-Match`.")}, content = @Content(mediaType = "application/json", schema = @Schema(implementation = PaymentResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "The resource does not exist, is soft-deleted, or is not visible to the caller (`RESOURCE_NOT_FOUND`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @GetMapping(path = "/payments/{paymentId}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<PaymentResponse> getPayment(
            @Parameter(description = "Identifier from the URI.") @PathVariable("paymentId") UUID paymentId,
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER) CallerPrincipal caller) {
        PaymentResponse result = payments.get(caller, paymentId);
        return ResponseEntity.ok()
                .eTag(ETags.of(result.version()))
                .body(result);
    }

    @Operation(operationId = "confirmPayment",
            summary = "Confirm payment",
            description = """
                **Access:** Member (owner).

                is the client-side confirmation after the gateway redirect or checkout widget. The server verifies the gateway signature. The webhook (PY7) is the source of truth, and both paths are idempotent.
                """,
            security = {@SecurityRequirement(name = "bearerAuth")})
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK", headers = {@Header(name = "ETag", description = "Resource `version` as a quoted string, for use in `If-Match`.")}, content = @Content(mediaType = "application/json", schema = @Schema(implementation = PaymentResponse.class))),
            @ApiResponse(responseCode = "400", description = "Syntax or field validation failed (`VALIDATION_FAILED`, `MALFORMED_REQUEST`). `details[]` lists each field.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "The resource does not exist, is soft-deleted, or is not visible to the caller (`RESOURCE_NOT_FOUND`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "`PAYMENT_INVALID_STATE`: Action not allowed in the payment's status.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "422", description = "`PAYMENT_SIGNATURE_INVALID`: Gateway signature check failed. `PAYMENT_AMOUNT_MISMATCH`: Gateway amount differs from the payment amount.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @PostMapping(path = "/payments/{paymentId}/confirmations", produces = MediaType.APPLICATION_JSON_VALUE, consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<PaymentResponse> confirmPayment(
            @Parameter(description = "Identifier from the URI.") @PathVariable("paymentId") UUID paymentId,
            @Valid @RequestBody ConfirmPaymentRequest body,
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER) CallerPrincipal caller) {
        PaymentResponse result = payments.confirm(caller, paymentId, body);
        return ResponseEntity.ok()
                .eTag(ETags.of(result.version()))
                .body(result);
    }

    @Operation(operationId = "cancelPayment",
            summary = "Cancel payment",
            description = """
                **Access:** Member (owner), SUPPORT.

                Send `If-Match` with the resource `version`. A missing header returns 428, a stale one returns 409 `VERSION_CONFLICT`.
                """,
            security = {@SecurityRequirement(name = "bearerAuth")})
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK", headers = {@Header(name = "ETag", description = "Resource `version` as a quoted string, for use in `If-Match`.")}, content = @Content(mediaType = "application/json", schema = @Schema(implementation = PaymentResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "The resource does not exist, is soft-deleted, or is not visible to the caller (`RESOURCE_NOT_FOUND`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "`VERSION_CONFLICT`: If-Match version is stale (optimistic lock). `PAYMENT_INVALID_STATE`: Action not allowed in the payment's status.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "428", description = "`If-Match` or `Idempotency-Key` header is missing (`PRECONDITION_REQUIRED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @PostMapping(path = "/payments/{paymentId}/cancel", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<PaymentResponse> cancelPayment(
            @Parameter(description = "Identifier from the URI.") @PathVariable("paymentId") UUID paymentId,
            @Parameter(description = "Current `version` of the resource, for example `\"3\"`. Missing: 428. Stale: 409 `VERSION_CONFLICT`.") @RequestHeader("If-Match") @Pattern(regexp = "^\"?[0-9]+\"?$") String ifMatch,
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER) CallerPrincipal caller) {
        PaymentResponse result = payments.cancel(caller, paymentId, ETags.parseIfMatch(ifMatch));
        return ResponseEntity.ok()
                .eTag(ETags.of(result.version()))
                .body(result);
    }

    @Operation(operationId = "receivePaymentWebhook",
            summary = "Receive payment webhook",
            description = """
                **Access:** System (signature header).

                de-duplicates by `externalEventId`, stores the raw payload, verifies the signature, then updates the attempt and payment. Unknown events are stored as `IGNORED`.
                """,
            security = {@SecurityRequirement(name = "webhookSignature")})
    @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true, description = "Provider-specific JSON event. The raw body is stored and verified against the signature header.", content = @Content(mediaType = "application/json", schema = @Schema(type = "object", additionalProperties = Schema.AdditionalPropertiesValue.TRUE)))
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Event accepted (also returned for duplicates).", content = @Content),
            @ApiResponse(responseCode = "401", description = "`PAYMENT_WEBHOOK_SIGNATURE_INVALID`: Webhook signature check failed.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "`PAYMENT_GATEWAY_NOT_FOUND`: Unknown or inactive gateway code.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @PostMapping(path = "/payments/webhooks/{gatewayCode}", produces = MediaType.APPLICATION_JSON_VALUE, consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Void> receivePaymentWebhook(
            @Parameter(description = "Provider code.") @PathVariable("gatewayCode") @Pattern(regexp = "^[A-Za-z0-9_-]{2,30}$") String gatewayCode,
            @RequestBody String rawBody,
            @Parameter(hidden = true) @RequestHeader(name = "X-Signature", required = false) String signature) {
        payments.receiveWebhook(gatewayCode, rawBody, signature, WebhookBodies.toMap(rawBody));
        return ResponseEntity.ok().build();
    }
}
