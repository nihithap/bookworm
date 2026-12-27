package com.bookworm.ordering.web.controller;

import com.bookworm.api.model.ApproveReturnRequest;
import com.bookworm.api.model.CreateReturnRequest;
import com.bookworm.api.model.ErrorResponse;
import com.bookworm.api.model.PageOfReturnResponse;
import com.bookworm.api.model.RejectReturnRequest;
import com.bookworm.api.model.ReturnReasonResponse;
import com.bookworm.api.model.ReturnResponse;
import com.bookworm.api.model.ReturnStatus;
import com.bookworm.common.security.CallerPrincipal;
import com.bookworm.ordering.application.service.ReturnService;
import com.bookworm.platform.web.Caller;
import com.bookworm.platform.web.ETags;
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
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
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
 * Return requests, approval and return reasons.
 *
 * <p>Operations RT2, RT1, RT3, RT4, RT5, RT6, RT7 of {@code openapi.yaml}. Role checks for staff-only operations are made here; ownership checks are made by the service.
 */
@RestController
@RequestMapping("/api/v1")
@Validated
@RequiredArgsConstructor
@Tag(name = "Returns")
public class ReturnController {

    private final ReturnService returns;

    @Operation(operationId = "listOrderReturns",
            summary = "List order returns",
            description = """
                **Access:** Member (owner), SUPPORT.
                """,
            security = {@SecurityRequirement(name = "bearerAuth")})
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = "application/json", array = @ArraySchema(schema = @Schema(implementation = ReturnResponse.class)))),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "The resource does not exist, is soft-deleted, or is not visible to the caller (`RESOURCE_NOT_FOUND`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @GetMapping(path = "/orders/{orderId}/returns", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<List<ReturnResponse>> listOrderReturns(
            @Parameter(description = "Identifier from the URI.") @PathVariable("orderId") UUID orderId,
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER) CallerPrincipal caller) {
        List<ReturnResponse> result = returns.listForOrder(caller, orderId);
        return ResponseEntity.ok()
                .body(result);
    }

    @Operation(operationId = "createReturn",
            summary = "Create return",
            description = """
                **Access:** Member (owner).
                """,
            security = {@SecurityRequirement(name = "bearerAuth")})
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Created", headers = {@Header(name = "Location", description = "URI of the created resource."), @Header(name = "ETag", description = "Resource `version` as a quoted string, for use in `If-Match`.")}, content = @Content(mediaType = "application/json", schema = @Schema(implementation = ReturnResponse.class))),
            @ApiResponse(responseCode = "400", description = "Syntax or field validation failed (`VALIDATION_FAILED`, `MALFORMED_REQUEST`). `details[]` lists each field.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "The resource does not exist, is soft-deleted, or is not visible to the caller (`RESOURCE_NOT_FOUND`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "422", description = "`RETURN_NOT_ALLOWED`: Store policy disables returns. `RETURN_ORDER_NOT_DELIVERED`: Order is not DELIVERED. `RETURN_WINDOW_EXPIRED`: Past return_window_days. `RETURN_REASON_INVALID`: Unknown reason code. `RETURN_LINE_NOT_RETURNABLE`: Digital lines cannot be returned. `RETURN_QUANTITY_EXCEEDED`: More than delivered minus already returned.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @PostMapping(path = "/orders/{orderId}/returns", produces = MediaType.APPLICATION_JSON_VALUE, consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ReturnResponse> createReturn(
            @Parameter(description = "Identifier from the URI.") @PathVariable("orderId") UUID orderId,
            @Valid @RequestBody CreateReturnRequest body,
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER) CallerPrincipal caller) {
        ReturnResponse result = returns.create(caller, orderId, body);
        return ResponseEntity.created(URI.create("/api/v1/returns/" + result.id()))
                .eTag(ETags.of(result.version()))
                .body(result);
    }

    @Operation(operationId = "listReturns",
            summary = "List returns",
            description = """
                **Access:** Member (own), SUPPORT (all).
                """,
            security = {@SecurityRequirement(name = "bearerAuth")})
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = "application/json", schema = @Schema(implementation = PageOfReturnResponse.class))),
            @ApiResponse(responseCode = "400", description = "Syntax or field validation failed (`VALIDATION_FAILED`, `MALFORMED_REQUEST`). `details[]` lists each field.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @GetMapping(path = "/returns", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<PageOfReturnResponse> listReturns(
            @RequestParam(name = "status", required = false) ReturnStatus status,
            @RequestParam(name = "orderId", required = false) UUID orderId,
            @Parameter(description = "Sort order.", schema = @Schema(type = "string", allowableValues = {"createdAt,desc", "createdAt,asc"})) @RequestParam(name = "sort", defaultValue = "createdAt,desc") @Pattern(regexp = "^(createdAt,desc|createdAt,asc)$") String sort,
            @Parameter(description = "Zero-based page index.") @RequestParam(name = "page", defaultValue = "0") @Min(0) int page,
            @Parameter(description = "Page size.") @RequestParam(name = "size", defaultValue = "20") @Min(1) @Max(100) int size,
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER) CallerPrincipal caller) {
        PageOfReturnResponse result = returns.list(caller, status == null ? null : status.name(), orderId, sort, page, size);
        return ResponseEntity.ok()
                .body(result);
    }

    @Operation(operationId = "getReturn",
            summary = "Get return",
            description = """
                **Access:** Member (owner), SUPPORT.
                """,
            security = {@SecurityRequirement(name = "bearerAuth")})
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK", headers = {@Header(name = "ETag", description = "Resource `version` as a quoted string, for use in `If-Match`.")}, content = @Content(mediaType = "application/json", schema = @Schema(implementation = ReturnResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "The resource does not exist, is soft-deleted, or is not visible to the caller (`RESOURCE_NOT_FOUND`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @GetMapping(path = "/returns/{returnId}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ReturnResponse> getReturn(
            @Parameter(description = "Identifier from the URI.") @PathVariable("returnId") UUID returnId,
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER) CallerPrincipal caller) {
        ReturnResponse result = returns.get(caller, returnId);
        return ResponseEntity.ok()
                .eTag(ETags.of(result.version()))
                .body(result);
    }

    @Operation(operationId = "approveReturn",
            summary = "Approve return",
            description = """
                **Access:** SUPPORT.

                Send `If-Match` with the resource `version`. A missing header returns 428, a stale one returns 409 `VERSION_CONFLICT`.
                """,
            security = {@SecurityRequirement(name = "bearerAuth")})
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK", headers = {@Header(name = "ETag", description = "Resource `version` as a quoted string, for use in `If-Match`.")}, content = @Content(mediaType = "application/json", schema = @Schema(implementation = ReturnResponse.class))),
            @ApiResponse(responseCode = "400", description = "Syntax or field validation failed (`VALIDATION_FAILED`, `MALFORMED_REQUEST`). `details[]` lists each field.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "Authenticated but not allowed: role, ownership or entitlement (`FORBIDDEN`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "The resource does not exist, is soft-deleted, or is not visible to the caller (`RESOURCE_NOT_FOUND`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "`VERSION_CONFLICT`: If-Match version is stale (optimistic lock). `RETURN_INVALID_STATE`: Return is not in a status that allows the action.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "428", description = "`If-Match` or `Idempotency-Key` header is missing (`PRECONDITION_REQUIRED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @PostMapping(path = "/returns/{returnId}/approve", produces = MediaType.APPLICATION_JSON_VALUE, consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ReturnResponse> approveReturn(
            @Parameter(description = "Identifier from the URI.") @PathVariable("returnId") UUID returnId,
            @Parameter(description = "Current `version` of the resource, for example `\"3\"`. Missing: 428. Stale: 409 `VERSION_CONFLICT`.") @RequestHeader("If-Match") @Pattern(regexp = "^\"?[0-9]+\"?$") String ifMatch,
            @Valid @RequestBody ApproveReturnRequest body,
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER) CallerPrincipal caller) {
        caller.requireAnyRole("SUPPORT");
        ReturnResponse result = returns.approve(caller, returnId, body, ETags.parseIfMatch(ifMatch));
        return ResponseEntity.ok()
                .eTag(ETags.of(result.version()))
                .body(result);
    }

    @Operation(operationId = "rejectReturn",
            summary = "Reject return",
            description = """
                **Access:** SUPPORT.

                Send `If-Match` with the resource `version`. A missing header returns 428, a stale one returns 409 `VERSION_CONFLICT`.
                """,
            security = {@SecurityRequirement(name = "bearerAuth")})
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK", headers = {@Header(name = "ETag", description = "Resource `version` as a quoted string, for use in `If-Match`.")}, content = @Content(mediaType = "application/json", schema = @Schema(implementation = ReturnResponse.class))),
            @ApiResponse(responseCode = "400", description = "Syntax or field validation failed (`VALIDATION_FAILED`, `MALFORMED_REQUEST`). `details[]` lists each field.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "Authenticated but not allowed: role, ownership or entitlement (`FORBIDDEN`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "The resource does not exist, is soft-deleted, or is not visible to the caller (`RESOURCE_NOT_FOUND`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "`VERSION_CONFLICT`: If-Match version is stale (optimistic lock). `RETURN_INVALID_STATE`: Return is not in a status that allows the action.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "428", description = "`If-Match` or `Idempotency-Key` header is missing (`PRECONDITION_REQUIRED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @PostMapping(path = "/returns/{returnId}/reject", produces = MediaType.APPLICATION_JSON_VALUE, consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ReturnResponse> rejectReturn(
            @Parameter(description = "Identifier from the URI.") @PathVariable("returnId") UUID returnId,
            @Parameter(description = "Current `version` of the resource, for example `\"3\"`. Missing: 428. Stale: 409 `VERSION_CONFLICT`.") @RequestHeader("If-Match") @Pattern(regexp = "^\"?[0-9]+\"?$") String ifMatch,
            @Valid @RequestBody RejectReturnRequest body,
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER) CallerPrincipal caller) {
        caller.requireAnyRole("SUPPORT");
        ReturnResponse result = returns.reject(caller, returnId, body, ETags.parseIfMatch(ifMatch));
        return ResponseEntity.ok()
                .eTag(ETags.of(result.version()))
                .body(result);
    }

    @Operation(operationId = "listReturnReasons",
            summary = "List return reasons",
            description = """
                **Access:** Public.
                """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = "application/json", array = @ArraySchema(schema = @Schema(implementation = ReturnReasonResponse.class)))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @GetMapping(path = "/return-reasons", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<List<ReturnReasonResponse>> listReturnReasons() {
        List<ReturnReasonResponse> result = returns.reasons();
        return ResponseEntity.ok()
                .body(result);
    }
}
