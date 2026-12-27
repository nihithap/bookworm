package com.bookworm.payment.web.controller;

import com.bookworm.api.model.ErrorResponse;
import com.bookworm.api.model.PageOfWalletTransactionResponse;
import com.bookworm.api.model.WalletAdjustmentRequest;
import com.bookworm.api.model.WalletResponse;
import com.bookworm.api.model.WalletTransactionResponse;
import com.bookworm.common.security.CallerPrincipal;
import com.bookworm.payment.application.service.WalletService;
import com.bookworm.payment.domain.model.WalletTransactionType;
import com.bookworm.platform.web.Caller;
import com.bookworm.platform.web.DateRanges;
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
import java.time.LocalDate;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Member wallet balance, transactions and staff adjustments.
 *
 * <p>Operations WA1, WA2, WA3 of {@code openapi.yaml}. Role checks for staff-only operations are made here; ownership checks are made by the service.
 */
@RestController
@RequestMapping("/api/v1")
@Validated
@RequiredArgsConstructor
@Tag(name = "Wallet")
public class WalletController {

    private final WalletService wallet;

    @Operation(operationId = "getWallet",
            summary = "Get wallet",
            description = """
                **Access:** Member.
                """,
            security = {@SecurityRequirement(name = "bearerAuth")})
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = "application/json", schema = @Schema(implementation = WalletResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @GetMapping(path = "/wallet", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<WalletResponse> getWallet(
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER) CallerPrincipal caller) {
        WalletResponse result = wallet.get(caller);
        return ResponseEntity.ok()
                .body(result);
    }

    @Operation(operationId = "listWalletTransactions",
            summary = "List wallet transactions",
            description = """
                **Access:** Member.
                """,
            security = {@SecurityRequirement(name = "bearerAuth")})
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = "application/json", schema = @Schema(implementation = PageOfWalletTransactionResponse.class))),
            @ApiResponse(responseCode = "400", description = "Syntax or field validation failed (`VALIDATION_FAILED`, `MALFORMED_REQUEST`). `details[]` lists each field.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @GetMapping(path = "/wallet/transactions", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<PageOfWalletTransactionResponse> listWalletTransactions(
            @Parameter(schema = @Schema(type = "string", allowableValues = {"CREDIT", "DEBIT", "HOLD", "RELEASE"})) @RequestParam(name = "type", required = false) @Pattern(regexp = "^(CREDIT|DEBIT|HOLD|RELEASE)$") String type,
            @Parameter(description = "Not later than `to`.") @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @Parameter(description = "Zero-based page index.") @RequestParam(name = "page", defaultValue = "0") @Min(0) int page,
            @Parameter(description = "Page size.") @RequestParam(name = "size", defaultValue = "20") @Min(1) @Max(100) int size,
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER) CallerPrincipal caller) {
        DateRanges.requireOrdered(from, to);
        PageOfWalletTransactionResponse result = wallet.transactions(caller, type == null ? null : WalletTransactionType.valueOf(type), DateRanges.start(from), DateRanges.end(to), page, size);
        return ResponseEntity.ok()
                .body(result);
    }

    @Operation(operationId = "createWalletAdjustment",
            summary = "Create wallet adjustment",
            description = """
                **Access:** SUPPORT, PLATFORM_ADMIN.

                Send a new `Idempotency-Key` (UUID) per logical operation. A replay returns the original result.
                """,
            security = {@SecurityRequirement(name = "bearerAuth")})
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Created", headers = {@Header(name = "Location", description = "URI of the created resource.")}, content = @Content(mediaType = "application/json", schema = @Schema(implementation = WalletTransactionResponse.class))),
            @ApiResponse(responseCode = "400", description = "Syntax or field validation failed (`VALIDATION_FAILED`, `MALFORMED_REQUEST`). `details[]` lists each field.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "Authenticated but not allowed: role, ownership or entitlement (`FORBIDDEN`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "`WALLET_FROZEN`: Wallet is frozen.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "422", description = "`WALLET_INSUFFICIENT_BALANCE`: Debit adjustment would make the balance negative. `IDEMPOTENCY_KEY_REUSED`: Same Idempotency-Key with a different body.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "428", description = "`If-Match` or `Idempotency-Key` header is missing (`PRECONDITION_REQUIRED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @PostMapping(path = "/wallet/adjustments", produces = MediaType.APPLICATION_JSON_VALUE, consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<WalletTransactionResponse> createWalletAdjustment(
            @Parameter(description = "Unique key per logical operation. A replay returns the original result. The same key with a different body returns 422 `IDEMPOTENCY_KEY_REUSED`.") @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody WalletAdjustmentRequest body,
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER) CallerPrincipal caller) {
        caller.requireAnyRole("SUPPORT", "PLATFORM_ADMIN");
        WalletTransactionResponse result = wallet.adjust(caller, body);
        return ResponseEntity.created(URI.create("/api/v1/wallet/transactions"))
                .body(result);
    }
}
