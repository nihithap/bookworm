package com.bookworm.payment.web.controller;

import com.bookworm.api.model.CreateRefundRequest;
import com.bookworm.api.model.ErrorResponse;
import com.bookworm.api.model.RefundResponse;
import com.bookworm.common.security.CallerPrincipal;
import com.bookworm.payment.application.service.RefundService;
import com.bookworm.platform.web.Caller;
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
import org.springframework.web.bind.annotation.RestController;

/**
 * Refunds against captured payments.
 *
 * <p>Operations PY9, PY8, PY10 of {@code openapi.yaml}. Role checks for staff-only operations are made here; ownership checks are made by the service.
 */
@RestController
@RequestMapping("/api/v1")
@Validated
@RequiredArgsConstructor
@Tag(name = "Refunds")
public class RefundController {

    private final RefundService refunds;

    @Operation(operationId = "listPaymentRefunds",
            summary = "List payment refunds",
            description = """
                **Access:** Member (owner), SUPPORT.
                """,
            security = {@SecurityRequirement(name = "bearerAuth")})
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = "application/json", array = @ArraySchema(schema = @Schema(implementation = RefundResponse.class)))),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "The resource does not exist, is soft-deleted, or is not visible to the caller (`RESOURCE_NOT_FOUND`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @GetMapping(path = "/payments/{paymentId}/refunds", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<List<RefundResponse>> listPaymentRefunds(
            @Parameter(description = "Identifier from the URI.") @PathVariable("paymentId") UUID paymentId,
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER) CallerPrincipal caller) {
        List<RefundResponse> result = refunds.listForPayment(caller, paymentId);
        return ResponseEntity.ok()
                .body(result);
    }

    @Operation(operationId = "createRefund",
            summary = "Create refund",
            description = """
                **Access:** SUPPORT.

                Send a new `Idempotency-Key` (UUID) per logical operation. A replay returns the original result.
                """,
            security = {@SecurityRequirement(name = "bearerAuth")})
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Created", headers = {@Header(name = "Location", description = "URI of the created resource.")}, content = @Content(mediaType = "application/json", schema = @Schema(implementation = RefundResponse.class))),
            @ApiResponse(responseCode = "400", description = "Syntax or field validation failed (`VALIDATION_FAILED`, `MALFORMED_REQUEST`). `details[]` lists each field.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "Authenticated but not allowed: role, ownership or entitlement (`FORBIDDEN`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "The resource does not exist, is soft-deleted, or is not visible to the caller (`RESOURCE_NOT_FOUND`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "`PAYMENT_NOT_REFUNDABLE`: Payment is not CAPTURED or PARTIALLY_REFUNDED.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "422", description = "`REFUND_EXCEEDS_CAPTURED`: Refund total would exceed the captured amount. `REFUND_RETURN_MISMATCH`: Return request is missing or belongs to another order. `IDEMPOTENCY_KEY_REUSED`: Same Idempotency-Key with a different body.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "428", description = "`If-Match` or `Idempotency-Key` header is missing (`PRECONDITION_REQUIRED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @PostMapping(path = "/payments/{paymentId}/refunds", produces = MediaType.APPLICATION_JSON_VALUE, consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<RefundResponse> createRefund(
            @Parameter(description = "Identifier from the URI.") @PathVariable("paymentId") UUID paymentId,
            @Parameter(description = "Unique key per logical operation. A replay returns the original result. The same key with a different body returns 422 `IDEMPOTENCY_KEY_REUSED`.") @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody CreateRefundRequest body,
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER) CallerPrincipal caller) {
        caller.requireAnyRole("SUPPORT");
        RefundResponse result = refunds.create(paymentId, body, idempotencyKey.toString());
        return ResponseEntity.created(URI.create("/api/v1/refunds/" + result.id()))
                .body(result);
    }

    @Operation(operationId = "getRefund",
            summary = "Get refund",
            description = """
                **Access:** Member (owner), SUPPORT.
                """,
            security = {@SecurityRequirement(name = "bearerAuth")})
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = "application/json", schema = @Schema(implementation = RefundResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "The resource does not exist, is soft-deleted, or is not visible to the caller (`RESOURCE_NOT_FOUND`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @GetMapping(path = "/refunds/{refundId}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<RefundResponse> getRefund(
            @Parameter(description = "Identifier from the URI.") @PathVariable("refundId") UUID refundId,
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER) CallerPrincipal caller) {
        RefundResponse result = refunds.get(caller, refundId);
        return ResponseEntity.ok()
                .body(result);
    }
}
