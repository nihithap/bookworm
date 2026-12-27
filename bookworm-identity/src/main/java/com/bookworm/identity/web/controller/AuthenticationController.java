package com.bookworm.identity.web.controller;

import com.bookworm.api.model.ErrorResponse;
import com.bookworm.api.model.GuestSessionRequest;
import com.bookworm.api.model.GuestSessionResponse;
import com.bookworm.api.model.LoginRequest;
import com.bookworm.api.model.LogoutRequest;
import com.bookworm.api.model.PasswordResetConfirmRequest;
import com.bookworm.api.model.PasswordResetRequest;
import com.bookworm.api.model.RefreshRequest;
import com.bookworm.api.model.RegisterRequest;
import com.bookworm.api.model.RegisterResponse;
import com.bookworm.api.model.ResendVerificationRequest;
import com.bookworm.api.model.TokenResponse;
import com.bookworm.api.model.VerifyEmailRequest;
import com.bookworm.common.security.CallerPrincipal;
import com.bookworm.identity.application.service.AuthenticationService;
import com.bookworm.platform.web.Caller;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.net.URI;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Guest sessions, registration, e-mail verification, login, token refresh, logout and password reset.
 *
 * <p>Operations A1, A2, A3, A4, A5, A6, A7, A8, A9 of {@code openapi.yaml}. Role checks for staff-only operations are made here; ownership checks are made by the service.
 */
@RestController
@RequestMapping("/api/v1")
@Validated
@RequiredArgsConstructor
@Tag(name = "Authentication")
public class AuthenticationController {

    private final AuthenticationService auth;

    @Operation(operationId = "createGuestSession",
            summary = "Create guest session",
            description = """
                **Access:** Public.
                """)
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Created", headers = {@Header(name = "Location", description = "URI of the created resource.")}, content = @Content(mediaType = "application/json", schema = @Schema(implementation = GuestSessionResponse.class))),
            @ApiResponse(responseCode = "400", description = "Syntax or field validation failed (`VALIDATION_FAILED`, `MALFORMED_REQUEST`). `details[]` lists each field.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "429", description = "Too many requests (`RATE_LIMITED`).", headers = {@Header(name = "Retry-After", description = "Seconds to wait before retrying.")}, content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @PostMapping(path = "/auth/guest-sessions", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<GuestSessionResponse> createGuestSession(
            @Valid @RequestBody(required = false) GuestSessionRequest body,
            @Parameter(hidden = true) HttpServletRequest httpRequest) {
        GuestSessionResponse result = auth.createGuestSession(body, ClientInfos.of(httpRequest));
        return ResponseEntity.created(URI.create("/api/v1/auth/guest-sessions/" + result.guestSessionId()))
                .body(result);
    }

    @Operation(operationId = "registerMember",
            summary = "Register member",
            description = """
                **Access:** Public / Guest.
                """,
            security = {@SecurityRequirement(name = "bearerAuth"), @SecurityRequirement(name = "guestToken")})
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Created", headers = {@Header(name = "Location", description = "URI of the created resource.")}, content = @Content(mediaType = "application/json", schema = @Schema(implementation = RegisterResponse.class))),
            @ApiResponse(responseCode = "400", description = "Syntax or field validation failed (`VALIDATION_FAILED`, `MALFORMED_REQUEST`). `details[]` lists each field.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "`AUTH_EMAIL_ALREADY_REGISTERED`: Active member with the same email exists. `AUTH_PHONE_ALREADY_REGISTERED`: Active member with the same phone exists.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "422", description = "`AUTH_WEAK_PASSWORD`: Password policy not met (details[] lists the failed rules).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "429", description = "Too many requests (`RATE_LIMITED`).", headers = {@Header(name = "Retry-After", description = "Seconds to wait before retrying.")}, content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @PostMapping(path = "/auth/register", produces = MediaType.APPLICATION_JSON_VALUE, consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<RegisterResponse> registerMember(
            @Valid @RequestBody RegisterRequest body) {
        RegisterResponse result = auth.register(body);
        return ResponseEntity.created(URI.create("/api/v1/users/me"))
                .body(result);
    }

    @Operation(operationId = "verifyEmail",
            summary = "Verify email",
            description = """
                **Access:** Public.
                """)
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "No Content", content = @Content),
            @ApiResponse(responseCode = "400", description = "Syntax or field validation failed (`VALIDATION_FAILED`, `MALFORMED_REQUEST`). `details[]` lists each field.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "`AUTH_TOKEN_INVALID`: Verification or reset token is unknown. `AUTH_TOKEN_EXPIRED`: Verification or reset token has expired.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "`AUTH_TOKEN_ALREADY_USED`: The one-time token was already used.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "429", description = "Too many requests (`RATE_LIMITED`).", headers = {@Header(name = "Retry-After", description = "Seconds to wait before retrying.")}, content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @PostMapping(path = "/auth/email-verifications", produces = MediaType.APPLICATION_JSON_VALUE, consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Void> verifyEmail(
            @Valid @RequestBody VerifyEmailRequest body) {
        auth.verifyEmail(body);
        return ResponseEntity.noContent().build();
    }

    @Operation(operationId = "resendEmailVerification",
            summary = "Resend email verification",
            description = """
                **Access:** Public.
                """)
    @ApiResponses({
            @ApiResponse(responseCode = "202", description = "Verification e-mail queued.", content = @Content),
            @ApiResponse(responseCode = "400", description = "Syntax or field validation failed (`VALIDATION_FAILED`, `MALFORMED_REQUEST`). `details[]` lists each field.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "429", description = "Too many requests (`RATE_LIMITED`).", headers = {@Header(name = "Retry-After", description = "Seconds to wait before retrying.")}, content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @PostMapping(path = "/auth/email-verifications/resend", produces = MediaType.APPLICATION_JSON_VALUE, consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Void> resendEmailVerification(
            @Valid @RequestBody ResendVerificationRequest body) {
        auth.resendVerification(body);
        return ResponseEntity.accepted().build();
    }

    @Operation(operationId = "login",
            summary = "Login",
            description = """
                **Access:** Public / Guest.

                can send `guestSessionId`. The server then runs `MergeGuestCart` and marks the guest session `CONVERTED`.

                increments `failed_attempts`. After 5 failures the account is locked for 15 minutes (`AUTH_ACCOUNT_LOCKED`, HTTP 423).
                """,
            security = {@SecurityRequirement(name = "bearerAuth"), @SecurityRequirement(name = "guestToken")})
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = "application/json", schema = @Schema(implementation = TokenResponse.class))),
            @ApiResponse(responseCode = "400", description = "Syntax or field validation failed (`VALIDATION_FAILED`, `MALFORMED_REQUEST`). `details[]` lists each field.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "`AUTH_INVALID_CREDENTIALS`: Email or password is wrong (the same message for both).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "`AUTH_ACCOUNT_SUSPENDED`: Member status is SUSPENDED. `AUTH_ACCOUNT_DEACTIVATED`: Member status is DEACTIVATED. `AUTH_EMAIL_NOT_VERIFIED`: Login blocked until email is verified.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "423", description = "`AUTH_ACCOUNT_LOCKED`: Too many failed logins. The body includes lockedUntil.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "429", description = "Too many requests (`RATE_LIMITED`).", headers = {@Header(name = "Retry-After", description = "Seconds to wait before retrying.")}, content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @PostMapping(path = "/auth/login", produces = MediaType.APPLICATION_JSON_VALUE, consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<TokenResponse> login(
            @Valid @RequestBody LoginRequest body,
            @Parameter(hidden = true) HttpServletRequest httpRequest) {
        TokenResponse result = auth.login(body, ClientInfos.of(httpRequest));
        return ResponseEntity.ok()
                .body(result);
    }

    @Operation(operationId = "refreshToken",
            summary = "Refresh token",
            description = """
                **Access:** Public.
                """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = "application/json", schema = @Schema(implementation = TokenResponse.class))),
            @ApiResponse(responseCode = "400", description = "Syntax or field validation failed (`VALIDATION_FAILED`, `MALFORMED_REQUEST`). `details[]` lists each field.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "`AUTH_REFRESH_TOKEN_INVALID`: Refresh token problems. `AUTH_REFRESH_TOKEN_EXPIRED`: Refresh token problems. `AUTH_REFRESH_TOKEN_REVOKED`: Refresh token problems.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "429", description = "Too many requests (`RATE_LIMITED`).", headers = {@Header(name = "Retry-After", description = "Seconds to wait before retrying.")}, content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @PostMapping(path = "/auth/token/refresh", produces = MediaType.APPLICATION_JSON_VALUE, consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<TokenResponse> refreshToken(
            @Valid @RequestBody RefreshRequest body,
            @Parameter(hidden = true) HttpServletRequest httpRequest) {
        TokenResponse result = auth.refresh(body, ClientInfos.of(httpRequest));
        return ResponseEntity.ok()
                .body(result);
    }

    @Operation(operationId = "logout",
            summary = "Logout",
            description = """
                **Access:** Member.

                revokes the refresh token (`auth_session.revoked_at`). The access token remains valid until it expires.
                """,
            security = {@SecurityRequirement(name = "bearerAuth")})
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "No Content", content = @Content),
            @ApiResponse(responseCode = "400", description = "Syntax or field validation failed (`VALIDATION_FAILED`, `MALFORMED_REQUEST`). `details[]` lists each field.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "429", description = "Too many requests (`RATE_LIMITED`).", headers = {@Header(name = "Retry-After", description = "Seconds to wait before retrying.")}, content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @PostMapping(path = "/auth/logout", produces = MediaType.APPLICATION_JSON_VALUE, consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Void> logout(
            @Valid @RequestBody LogoutRequest body,
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER) CallerPrincipal caller) {
        auth.logout(body);
        return ResponseEntity.noContent().build();
    }

    @Operation(operationId = "requestPasswordReset",
            summary = "Request password reset",
            description = """
                **Access:** Public.

                always returns 202, whether or not the email exists.
                """)
    @ApiResponses({
            @ApiResponse(responseCode = "202", description = "Accepted. Always returned, whether or not the e-mail address exists.", content = @Content),
            @ApiResponse(responseCode = "400", description = "Syntax or field validation failed (`VALIDATION_FAILED`, `MALFORMED_REQUEST`). `details[]` lists each field.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "429", description = "Too many requests (`RATE_LIMITED`).", headers = {@Header(name = "Retry-After", description = "Seconds to wait before retrying.")}, content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @PostMapping(path = "/auth/password-resets", produces = MediaType.APPLICATION_JSON_VALUE, consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Void> requestPasswordReset(
            @Valid @RequestBody PasswordResetRequest body) {
        auth.requestPasswordReset(body);
        return ResponseEntity.accepted().build();
    }

    @Operation(operationId = "confirmPasswordReset",
            summary = "Confirm password reset",
            description = """
                **Access:** Public.
                """)
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "No Content", content = @Content),
            @ApiResponse(responseCode = "400", description = "Syntax or field validation failed (`VALIDATION_FAILED`, `MALFORMED_REQUEST`). `details[]` lists each field.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "`AUTH_TOKEN_INVALID`: Verification or reset token is unknown. `AUTH_TOKEN_EXPIRED`: Verification or reset token has expired.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "`AUTH_TOKEN_ALREADY_USED`: The one-time token was already used.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "422", description = "`AUTH_WEAK_PASSWORD`: Password policy not met (details[] lists the failed rules).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "429", description = "Too many requests (`RATE_LIMITED`).", headers = {@Header(name = "Retry-After", description = "Seconds to wait before retrying.")}, content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @PostMapping(path = "/auth/password-resets/confirm", produces = MediaType.APPLICATION_JSON_VALUE, consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Void> confirmPasswordReset(
            @Valid @RequestBody PasswordResetConfirmRequest body) {
        auth.confirmPasswordReset(body);
        return ResponseEntity.noContent().build();
    }
}
