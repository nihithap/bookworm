package com.bookworm.fulfilment.web.controller;

import com.bookworm.api.model.ActiveStatus;
import com.bookworm.api.model.CarrierRequest;
import com.bookworm.api.model.CarrierResponse;
import com.bookworm.api.model.ErrorResponse;
import com.bookworm.api.model.PageOfCarrierResponse;
import com.bookworm.common.security.CallerPrincipal;
import com.bookworm.fulfilment.application.service.CarrierService;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Carrier administration.
 *
 * <p>Operations SH18, SH19, SH20, SH21 of {@code openapi.yaml}. Role checks for staff-only operations are made here; ownership checks are made by the service.
 */
@RestController
@RequestMapping("/api/v1")
@Validated
@RequiredArgsConstructor
@Tag(name = "Carriers")
public class CarrierController {

    private final CarrierService carriers;

    @Operation(operationId = "listCarriers",
            summary = "List carriers",
            description = """
                **Access:** STORE_ADMIN, PLATFORM_ADMIN.
                """,
            security = {@SecurityRequirement(name = "bearerAuth")})
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = "application/json", schema = @Schema(implementation = PageOfCarrierResponse.class))),
            @ApiResponse(responseCode = "400", description = "Syntax or field validation failed (`VALIDATION_FAILED`, `MALFORMED_REQUEST`). `details[]` lists each field.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "Authenticated but not allowed: role, ownership or entitlement (`FORBIDDEN`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @GetMapping(path = "/carriers", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<PageOfCarrierResponse> listCarriers(
            @RequestParam(name = "status", required = false) ActiveStatus status,
            @Parameter(description = "Zero-based page index.") @RequestParam(name = "page", defaultValue = "0") @Min(0) int page,
            @Parameter(description = "Page size.") @RequestParam(name = "size", defaultValue = "20") @Min(1) @Max(100) int size,
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER) CallerPrincipal caller) {
        caller.requireAnyRole("STORE_ADMIN", "PLATFORM_ADMIN");
        PageOfCarrierResponse result = carriers.list(status, Paging.of(page, size));
        return ResponseEntity.ok()
                .body(result);
    }

    @Operation(operationId = "createCarrier",
            summary = "Create carrier",
            description = """
                **Access:** PLATFORM_ADMIN.
                """,
            security = {@SecurityRequirement(name = "bearerAuth")})
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Created", headers = {@Header(name = "Location", description = "URI of the created resource."), @Header(name = "ETag", description = "Resource `version` as a quoted string, for use in `If-Match`.")}, content = @Content(mediaType = "application/json", schema = @Schema(implementation = CarrierResponse.class))),
            @ApiResponse(responseCode = "400", description = "Syntax or field validation failed (`VALIDATION_FAILED`, `MALFORMED_REQUEST`). `details[]` lists each field.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "Authenticated but not allowed: role, ownership or entitlement (`FORBIDDEN`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "`CARRIER_CODE_ALREADY_EXISTS`: Carrier code in use.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @PostMapping(path = "/carriers", produces = MediaType.APPLICATION_JSON_VALUE, consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<CarrierResponse> createCarrier(
            @Valid @RequestBody CarrierRequest body,
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER) CallerPrincipal caller) {
        caller.requireAnyRole("PLATFORM_ADMIN");
        CarrierResponse result = carriers.create(body, caller);
        return ResponseEntity.created(URI.create("/api/v1/carriers/" + result.id()))
                .eTag(ETags.of(result.version()))
                .body(result);
    }

    @Operation(operationId = "updateCarrier",
            summary = "Update carrier",
            description = """
                **Access:** PLATFORM_ADMIN.

                Send `If-Match` with the resource `version`. A missing header returns 428, a stale one returns 409 `VERSION_CONFLICT`.
                """,
            security = {@SecurityRequirement(name = "bearerAuth")})
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK", headers = {@Header(name = "ETag", description = "Resource `version` as a quoted string, for use in `If-Match`.")}, content = @Content(mediaType = "application/json", schema = @Schema(implementation = CarrierResponse.class))),
            @ApiResponse(responseCode = "400", description = "Syntax or field validation failed (`VALIDATION_FAILED`, `MALFORMED_REQUEST`). `details[]` lists each field.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "Authenticated but not allowed: role, ownership or entitlement (`FORBIDDEN`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "The resource does not exist, is soft-deleted, or is not visible to the caller (`RESOURCE_NOT_FOUND`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "`VERSION_CONFLICT`: If-Match version is stale (optimistic lock). `CARRIER_CODE_ALREADY_EXISTS`: Carrier code in use.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "428", description = "`If-Match` or `Idempotency-Key` header is missing (`PRECONDITION_REQUIRED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @PutMapping(path = "/carriers/{carrierId}", produces = MediaType.APPLICATION_JSON_VALUE, consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<CarrierResponse> updateCarrier(
            @Parameter(description = "Identifier from the URI.") @PathVariable("carrierId") UUID carrierId,
            @Parameter(description = "Current `version` of the resource, for example `\"3\"`. Missing: 428. Stale: 409 `VERSION_CONFLICT`.") @RequestHeader("If-Match") @Pattern(regexp = "^\"?[0-9]+\"?$") String ifMatch,
            @Valid @RequestBody CarrierRequest body,
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER) CallerPrincipal caller) {
        caller.requireAnyRole("PLATFORM_ADMIN");
        CarrierResponse result = carriers.update(carrierId, body, ETags.parseIfMatch(ifMatch), caller);
        return ResponseEntity.ok()
                .eTag(ETags.of(result.version()))
                .body(result);
    }

    @Operation(operationId = "deleteCarrier",
            summary = "Delete carrier",
            description = """
                **Access:** PLATFORM_ADMIN.

                Send `If-Match` with the resource `version`. A missing header returns 428, a stale one returns 409 `VERSION_CONFLICT`.
                """,
            security = {@SecurityRequirement(name = "bearerAuth")})
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "No Content", content = @Content),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "Authenticated but not allowed: role, ownership or entitlement (`FORBIDDEN`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "The resource does not exist, is soft-deleted, or is not visible to the caller (`RESOURCE_NOT_FOUND`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "`VERSION_CONFLICT`: If-Match version is stale (optimistic lock). `CARRIER_IN_USE`: Carrier is referenced by a shipment that is not closed.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "428", description = "`If-Match` or `Idempotency-Key` header is missing (`PRECONDITION_REQUIRED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @DeleteMapping(path = "/carriers/{carrierId}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Void> deleteCarrier(
            @Parameter(description = "Identifier from the URI.") @PathVariable("carrierId") UUID carrierId,
            @Parameter(description = "Current `version` of the resource, for example `\"3\"`. Missing: 428. Stale: 409 `VERSION_CONFLICT`.") @RequestHeader("If-Match") @Pattern(regexp = "^\"?[0-9]+\"?$") String ifMatch,
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER) CallerPrincipal caller) {
        caller.requireAnyRole("PLATFORM_ADMIN");
        carriers.delete(carrierId, ETags.parseIfMatch(ifMatch), caller);
        return ResponseEntity.noContent().build();
    }
}
