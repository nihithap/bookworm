package com.bookworm.fulfilment.web.controller;

import com.bookworm.api.model.ErrorResponse;
import com.bookworm.api.model.ReturnShipmentResponse;
import com.bookworm.api.model.ScheduleReturnPickupRequest;
import com.bookworm.common.security.CallerPrincipal;
import com.bookworm.fulfilment.application.service.ReturnShipmentService;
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
import jakarta.validation.constraints.Pattern;
import java.net.URI;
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
 * Return pickup scheduling and receipt.
 *
 * <p>Operations SH7, SH15, SH16 of {@code openapi.yaml}. Role checks for staff-only operations are made here; ownership checks are made by the service.
 */
@RestController
@RequestMapping("/api/v1")
@Validated
@RequiredArgsConstructor
@Tag(name = "Return Shipments")
public class ReturnShipmentController {

    private final ReturnShipmentService returnShipments;

    @Operation(operationId = "getReturnShipment",
            summary = "Get return shipment",
            description = """
                **Access:** Member (owner), SUPPORT, STORE_ADMIN.
                """,
            security = {@SecurityRequirement(name = "bearerAuth")})
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK", headers = {@Header(name = "ETag", description = "Resource `version` as a quoted string, for use in `If-Match`.")}, content = @Content(mediaType = "application/json", schema = @Schema(implementation = ReturnShipmentResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "The resource does not exist, is soft-deleted, or is not visible to the caller (`RESOURCE_NOT_FOUND`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @GetMapping(path = "/returns/{returnId}/shipment", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ReturnShipmentResponse> getReturnShipment(
            @Parameter(description = "Identifier from the URI.") @PathVariable("returnId") UUID returnId,
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER) CallerPrincipal caller) {
        ReturnShipmentResponse result = returnShipments.get(caller, returnId);
        return ResponseEntity.ok()
                .eTag(ETags.of(result.version()))
                .body(result);
    }

    @Operation(operationId = "scheduleReturnPickup",
            summary = "Schedule return pickup",
            description = """
                **Access:** STORE_ADMIN, SUPPORT.

                is the manual fallback when the automatic scheduling after RT5 failed. There is at most one return shipment per return request.
                """,
            security = {@SecurityRequirement(name = "bearerAuth")})
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Created", headers = {@Header(name = "Location", description = "URI of the created resource."), @Header(name = "ETag", description = "Resource `version` as a quoted string, for use in `If-Match`.")}, content = @Content(mediaType = "application/json", schema = @Schema(implementation = ReturnShipmentResponse.class))),
            @ApiResponse(responseCode = "400", description = "Syntax or field validation failed (`VALIDATION_FAILED`, `MALFORMED_REQUEST`). `details[]` lists each field.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "Authenticated but not allowed: role, ownership or entitlement (`FORBIDDEN`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "`RESOURCE_NOT_FOUND`: The resource does not exist, is soft-deleted, or is not visible to the caller. `CARRIER_NOT_FOUND`: Unknown or inactive carrier code.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "`RETURN_INVALID_STATE`: Return is not in a status that allows the action. `RETURN_PICKUP_ALREADY_SCHEDULED`: The return already has a return shipment.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @PostMapping(path = "/returns/{returnId}/shipment", produces = MediaType.APPLICATION_JSON_VALUE, consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ReturnShipmentResponse> scheduleReturnPickup(
            @Parameter(description = "Identifier from the URI.") @PathVariable("returnId") UUID returnId,
            @Valid @RequestBody ScheduleReturnPickupRequest body,
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER) CallerPrincipal caller) {
        caller.requireAnyRole("STORE_ADMIN", "SUPPORT");
        ReturnShipmentResponse result = returnShipments.schedulePickup(caller, returnId, body);
        return ResponseEntity.created(URI.create("/api/v1/returns/" + returnId + "/shipment"))
                .eTag(ETags.of(result.version()))
                .body(result);
    }

    @Operation(operationId = "receiveReturnShipment",
            summary = "Receive return shipment",
            description = """
                **Access:** STORE_ADMIN.

                moves the return shipment to `RECEIVED` and the return request to `RECEIVED`.

                Send `If-Match` with the resource `version`. A missing header returns 428, a stale one returns 409 `VERSION_CONFLICT`.
                """,
            security = {@SecurityRequirement(name = "bearerAuth")})
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK", headers = {@Header(name = "ETag", description = "Resource `version` as a quoted string, for use in `If-Match`.")}, content = @Content(mediaType = "application/json", schema = @Schema(implementation = ReturnShipmentResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "Authenticated but not allowed: role, ownership or entitlement (`FORBIDDEN`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "The resource does not exist, is soft-deleted, or is not visible to the caller (`RESOURCE_NOT_FOUND`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "`VERSION_CONFLICT`: If-Match version is stale (optimistic lock). `RETURN_SHIPMENT_INVALID_STATE`: The return shipment is not PICKUP_SCHEDULED or IN_TRANSIT.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "428", description = "`If-Match` or `Idempotency-Key` header is missing (`PRECONDITION_REQUIRED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @PostMapping(path = "/returns/{returnId}/shipment/receive", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ReturnShipmentResponse> receiveReturnShipment(
            @Parameter(description = "Identifier from the URI.") @PathVariable("returnId") UUID returnId,
            @Parameter(description = "Current `version` of the resource, for example `\"3\"`. Missing: 428. Stale: 409 `VERSION_CONFLICT`.") @RequestHeader("If-Match") @Pattern(regexp = "^\"?[0-9]+\"?$") String ifMatch,
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER) CallerPrincipal caller) {
        caller.requireAnyRole("STORE_ADMIN");
        ReturnShipmentResponse result = returnShipments.receive(caller, returnId, ETags.parseIfMatch(ifMatch));
        return ResponseEntity.ok()
                .eTag(ETags.of(result.version()))
                .body(result);
    }
}
