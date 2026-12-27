package com.bookworm.identity.application.service;

import com.bookworm.api.model.GuestSessionRequest;
import com.bookworm.api.model.GuestSessionResponse;
import com.bookworm.api.model.LoginRequest;
import com.bookworm.api.model.LogoutRequest;
import com.bookworm.api.model.MemberSummary;
import com.bookworm.api.model.PasswordResetConfirmRequest;
import com.bookworm.api.model.PasswordResetRequest;
import com.bookworm.api.model.RefreshRequest;
import com.bookworm.api.model.RegisterRequest;
import com.bookworm.api.model.RegisterResponse;
import com.bookworm.api.model.ResendVerificationRequest;
import com.bookworm.api.model.TokenResponse;
import com.bookworm.api.model.VerifyEmailRequest;
import com.bookworm.common.error.DomainException;
import com.bookworm.common.error.ErrorCode;
import com.bookworm.common.security.CallerPrincipal;
import com.bookworm.contracts.port.CartPorts.GuestCartMergePort;
import com.bookworm.contracts.port.ReferenceDataPort;
import com.bookworm.identity.application.command.ClientInfo;
import com.bookworm.identity.application.port.AccessTokenIssuer;
import com.bookworm.identity.application.port.MemberNotifier;
import com.bookworm.identity.config.AuthProperties;
import com.bookworm.identity.domain.model.AuthSession;
import com.bookworm.identity.domain.model.GuestSession;
import com.bookworm.identity.domain.model.GuestSessionStatus;
import com.bookworm.identity.domain.model.Member;
import com.bookworm.identity.domain.model.MemberCredential;
import com.bookworm.identity.domain.model.MemberEntitlement;
import com.bookworm.identity.domain.model.MemberRole;
import com.bookworm.identity.domain.model.MemberStatus;
import com.bookworm.identity.domain.model.MemberToken;
import com.bookworm.identity.domain.model.MemberTokenTokenType;
import com.bookworm.identity.domain.model.Role;
import com.bookworm.identity.domain.model.RoleEntitlement;
import com.bookworm.identity.domain.repository.AuthSessionRepository;
import com.bookworm.identity.domain.repository.GuestSessionRepository;
import com.bookworm.identity.domain.repository.MemberCredentialRepository;
import com.bookworm.identity.domain.repository.MemberRepository;
import com.bookworm.identity.domain.repository.MemberTokenRepository;
import com.bookworm.identity.domain.repository.RoleRepository;
import com.bookworm.identity.domain.service.PasswordPolicy;
import com.bookworm.identity.infrastructure.port.TokenCodec;
import com.bookworm.identity.web.mapper.MemberMapper;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Registration, e-mail verification, sign-in, token refresh, sign-out, password reset and guest sessions
 * (operations A1 to A9).
 *
 * <p>Transactions: every public method is one transaction. {@link #login} and {@link #refresh} do not roll back on
 * a {@link DomainException}, because they must keep the failed-attempt counter and the revocation of a replayed
 * refresh token. All other methods validate before they write, so rolling back loses nothing.
 *
 * <p>Logging: member ids only. No e-mail address, phone number, password or token reaches a log line.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class AuthenticationService {

    private static final String HASH_ALGORITHM = "BCRYPT";
    private static final String CUSTOMER_ROLE = "CUSTOMER";

    private final MemberRepository members;
    private final MemberCredentialRepository credentials;
    private final MemberTokenRepository memberTokens;
    private final AuthSessionRepository sessions;
    private final GuestSessionRepository guestSessions;
    private final RoleRepository roles;
    private final PasswordEncoder passwordEncoder;
    private final AccessTokenIssuer accessTokens;
    private final MemberNotifier notifier;
    private final GuestCartMergePort guestCartMerge;
    private final ReferenceDataPort referenceData;
    private final MemberMapper memberMapper;
    private final AuthProperties props;

    private volatile String dummyHash;

    // ------------------------------------------------------------------ A1

    public GuestSessionResponse createGuestSession(GuestSessionRequest request, ClientInfo client) {
        String token = TokenCodec.newToken();
        GuestSession gs = new GuestSession();
        gs.setTokenHash(TokenCodec.sha256(token));
        gs.setExpiresAt(Instant.now().plus(props.guestSessionTtl()));
        gs.setIpAddress(client.inet());
        String agent = request != null && request.userAgent() != null ? request.userAgent() : client.userAgent();
        gs.setUserAgent(agent == null ? null : agent.substring(0, Math.min(255, agent.length())));
        guestSessions.save(gs);
        log.info("Guest session {} created", gs.getId());
        return new GuestSessionResponse(gs.getId(), token, gs.getExpiresAt());
    }

    /** Resolves a guest token from the {@code X-Guest-Token} header. Used by the web filter. */
    @Transactional(readOnly = true)
    public CallerPrincipal authenticateGuest(String guestToken) {
        GuestSession gs = guestSessions.findByTokenHash(TokenCodec.sha256(guestToken))
                .filter(g -> g.getStatus() == GuestSessionStatus.ACTIVE && g.getExpiresAt().isAfter(Instant.now()))
                .orElseThrow(() -> new DomainException(ErrorCode.CART_GUEST_SESSION_INVALID));
        return CallerPrincipal.guest(gs.getId(), null);
    }

    // ------------------------------------------------------------------ A2

    public RegisterResponse register(RegisterRequest request) {
        if (!Boolean.TRUE.equals(request.acceptTerms())) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "The terms must be accepted",
                    Map.of("field", "acceptTerms"));
        }
        String email = normalizeEmail(request.email());
        String phone = blankToNull(request.phone());

        List<String> weak = PasswordPolicy.violations(request.password(), email);
        if (!weak.isEmpty()) {
            throw new DomainException(ErrorCode.AUTH_WEAK_PASSWORD, ErrorCode.AUTH_WEAK_PASSWORD.defaultMessage(),
                    Map.of("rules", weak));
        }
        if (members.existsByEmail(email)) {
            throw new DomainException(ErrorCode.AUTH_EMAIL_ALREADY_REGISTERED);
        }
        if (phone != null && members.existsByPhone(phone)) {
            throw new DomainException(ErrorCode.AUTH_PHONE_ALREADY_REGISTERED);
        }
        UUID languageId = null;
        if (request.preferredLanguage() != null) {
            languageId = referenceData.languageId(request.preferredLanguage())
                    .orElseThrow(() -> new DomainException(ErrorCode.VALIDATION_FAILED, "Unknown language",
                            Map.of("field", "preferredLanguage")));
        }
        Role customer = roles.findByCode(CUSTOMER_ROLE)
                .orElseThrow(() -> new IllegalStateException("Role CUSTOMER is not seeded"));

        Member m = new Member();
        m.setEmail(email);
        m.setPhone(phone);
        m.setFirstName(request.firstName().trim());
        m.setLastName(blankToNull(request.lastName()));
        m.setStatus(MemberStatus.REGISTERED);
        m.setPreferredLanguageId(languageId);
        MemberRole mr = new MemberRole();
        mr.setRole(customer);
        m.addMemberRole(mr);
        try {
            members.saveAndFlush(m);
        } catch (DataIntegrityViolationException e) {
            // two registrations raced past the exists check; the unique index decided
            throw new DomainException(ErrorCode.AUTH_EMAIL_ALREADY_REGISTERED);
        }

        MemberCredential cred = new MemberCredential();
        cred.setMember(m);
        cred.setPasswordHash(passwordEncoder.encode(request.password()));
        cred.setHashAlgorithm(HASH_ALGORITHM);
        credentials.save(cred);

        String token = issueMemberToken(m, MemberTokenTokenType.EMAIL_VERIFY, props.verificationTokenTtl());
        notifier.sendEmailVerification(m.getId(), m.getEmail(), m.getFirstName(), token);

        if (request.guestSessionId() != null) {
            guestCartMerge.mergeIfPossible(request.guestSessionId(), m.getId());
        }
        log.info("Member {} registered", m.getId());
        return new RegisterResponse(m.getId(), m.getEmail(), RegisterResponse.Status.REGISTERED, true);
    }

    // ------------------------------------------------------------------ A3, A4

    public void verifyEmail(VerifyEmailRequest request) {
        MemberToken t = usableToken(request.token(), MemberTokenTokenType.EMAIL_VERIFY);
        Member m = t.getMember();
        t.setUsedAt(Instant.now());
        if (m.getStatus() == MemberStatus.REGISTERED) {
            m.setStatus(MemberStatus.ACTIVE);
        }
        if (m.getEmailVerifiedAt() == null) {
            m.setEmailVerifiedAt(Instant.now());
        }
        log.info("Member {} verified the e-mail address", m.getId());
    }

    /** Always succeeds from the caller's view, so the endpoint cannot be used to find out who is registered. */
    public void resendVerification(ResendVerificationRequest request) {
        members.findByEmail(normalizeEmail(request.email()))
                .filter(m -> m.getStatus() == MemberStatus.REGISTERED)
                .ifPresentOrElse(m -> {
                    closeOpenTokens(m, MemberTokenTokenType.EMAIL_VERIFY);
                    String token = issueMemberToken(m, MemberTokenTokenType.EMAIL_VERIFY, props.verificationTokenTtl());
                    notifier.sendEmailVerification(m.getId(), m.getEmail(), m.getFirstName(), token);
                    log.info("Verification token re-issued for member {}", m.getId());
                }, () -> log.debug("Resend verification ignored: no member awaiting verification"));
    }

    // ------------------------------------------------------------------ A5

    @Transactional(noRollbackFor = DomainException.class)
    public TokenResponse login(LoginRequest request, ClientInfo client) {
        Instant now = Instant.now();
        Member m = members.findByEmail(normalizeEmail(request.email())).orElse(null);
        MemberCredential cred = m == null ? null : credentials.findByMemberId(m.getId()).orElse(null);
        if (m == null || cred == null) {
            passwordEncoder.matches(request.password(), dummyHash()); // same work as a real check
            log.warn("Login rejected: unknown credentials");
            throw new DomainException(ErrorCode.AUTH_INVALID_CREDENTIALS);
        }
        if (cred.getLockedUntil() != null) {
            if (cred.getLockedUntil().isAfter(now)) {
                log.warn("Login rejected: member {} is locked", m.getId());
                throw DomainException.of(ErrorCode.AUTH_ACCOUNT_LOCKED, "lockedUntil", cred.getLockedUntil().toString());
            }
            cred.setLockedUntil(null);
            cred.setFailedAttempts((short) 0);
        }
        if (!passwordEncoder.matches(request.password(), cred.getPasswordHash())) {
            int failed = cred.getFailedAttempts() + 1;
            cred.setFailedAttempts((short) failed);
            if (failed >= props.maxFailedAttempts()) {
                cred.setLockedUntil(now.plus(props.lockDuration()));
                log.warn("Member {} locked after {} failed logins", m.getId(), failed);
            } else {
                log.warn("Login rejected for member {}: wrong password ({} failed)", m.getId(), failed);
            }
            throw new DomainException(ErrorCode.AUTH_INVALID_CREDENTIALS);
        }
        requireSignInAllowed(m);

        cred.setFailedAttempts((short) 0);
        cred.setLockedUntil(null);
        m.setLastLoginAt(now);

        boolean merged = false;
        if (request.guestSessionId() != null) {
            try {
                merged = guestCartMerge.mergeIfPossible(request.guestSessionId(), m.getId());
            } catch (DomainException e) {
                log.warn("Guest cart of session {} not merged: {}", request.guestSessionId(), e.code());
            }
        }
        log.info("Member {} signed in (cartMerged={})", m.getId(), merged);
        return tokens(m, client, merged);
    }

    // ------------------------------------------------------------------ A6

    /**
     * Rotates the refresh token. Presenting a token that was already rotated or revoked means it may have been
     * stolen, so every session of the member is revoked.
     */
    @Transactional(noRollbackFor = DomainException.class)
    public TokenResponse refresh(RefreshRequest request, ClientInfo client) {
        Instant now = Instant.now();
        AuthSession s = sessions.findByRefreshTokenHash(TokenCodec.sha256(request.refreshToken()))
                .orElseThrow(() -> new DomainException(ErrorCode.AUTH_REFRESH_TOKEN_INVALID));
        Member m = s.getMember();
        if (s.getRevokedAt() != null) {
            revokeAllSessions(m.getId(), now);
            log.warn("Revoked refresh token replayed: all sessions of member {} revoked", m.getId());
            throw new DomainException(ErrorCode.AUTH_REFRESH_TOKEN_REVOKED);
        }
        if (!s.getExpiresAt().isAfter(now)) {
            throw new DomainException(ErrorCode.AUTH_REFRESH_TOKEN_EXPIRED);
        }
        requireSignInAllowed(m);
        s.setRevokedAt(now);
        log.info("Refresh token of member {} rotated", m.getId());
        return tokens(m, client, false);
    }

    // ------------------------------------------------------------------ A7

    /** Idempotent: an unknown or already revoked token is not an error. */
    public void logout(LogoutRequest request) {
        sessions.findByRefreshTokenHash(TokenCodec.sha256(request.refreshToken()))
                .filter(s -> s.getRevokedAt() == null)
                .ifPresent(s -> {
                    s.setRevokedAt(Instant.now());
                    log.info("Member {} signed out", s.getMember().getId());
                });
    }

    // ------------------------------------------------------------------ A8, A9

    /** Always succeeds from the caller's view. */
    public void requestPasswordReset(PasswordResetRequest request) {
        members.findByEmail(normalizeEmail(request.email()))
                .filter(m -> m.getStatus() == MemberStatus.ACTIVE)
                .ifPresentOrElse(m -> {
                    closeOpenTokens(m, MemberTokenTokenType.PASSWORD_RESET);
                    String token = issueMemberToken(m, MemberTokenTokenType.PASSWORD_RESET, props.passwordResetTokenTtl());
                    notifier.sendPasswordReset(m.getId(), m.getEmail(), m.getFirstName(), token);
                    log.info("Password reset requested for member {}", m.getId());
                }, () -> log.debug("Password reset ignored: no active member"));
    }

    public void confirmPasswordReset(PasswordResetConfirmRequest request) {
        MemberToken t = usableToken(request.token(), MemberTokenTokenType.PASSWORD_RESET);
        Member m = t.getMember();
        List<String> weak = PasswordPolicy.violations(request.newPassword(), m.getEmail());
        if (!weak.isEmpty()) {
            throw new DomainException(ErrorCode.AUTH_WEAK_PASSWORD, ErrorCode.AUTH_WEAK_PASSWORD.defaultMessage(),
                    Map.of("rules", weak));
        }
        MemberCredential cred = credentials.findByMemberId(m.getId()).orElseThrow(
                () -> new IllegalStateException("Member " + m.getId() + " has no credential"));
        Instant now = Instant.now();
        cred.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        cred.setHashAlgorithm(HASH_ALGORITHM);
        cred.setPasswordChangedAt(now);
        cred.setFailedAttempts((short) 0);
        cred.setLockedUntil(null);
        t.setUsedAt(now);
        revokeAllSessions(m.getId(), now);
        log.info("Password of member {} reset; all sessions revoked", m.getId());
    }

    // ------------------------------------------------------------------ helpers

    private TokenResponse tokens(Member m, ClientInfo client, boolean cartMerged) {
        Set<String> roleCodes = roleCodes(m);
        AccessTokenIssuer.IssuedToken access = accessTokens.issue(m.getId(), roleCodes);
        String refresh = TokenCodec.newToken();
        AuthSession s = new AuthSession();
        s.setMember(m);
        s.setRefreshTokenHash(TokenCodec.sha256(refresh));
        s.setIssuedAt(Instant.now());
        s.setExpiresAt(s.getIssuedAt().plus(props.refreshTokenTtl()));
        s.setIpAddress(client.inet());
        s.setUserAgent(client.agent());
        sessions.save(s);
        return new TokenResponse(access.value(), TokenResponse.TokenType.Bearer,
                (int) props.accessTokenTtl().toSeconds(), refresh, s.getExpiresAt(), summary(m, roleCodes), cartMerged);
    }

    private MemberSummary summary(Member m, Set<String> roleCodes) {
        MemberSummary base = memberMapper.toMemberSummary(m);
        return new MemberSummary(base.id(), base.firstName(), base.lastName(), base.email(),
                List.copyOf(roleCodes), List.copyOf(entitlementCodes(m)));
    }

    private Set<String> roleCodes(Member m) {
        Set<String> out = new TreeSet<>();
        for (MemberRole mr : m.getRoles()) {
            out.add(mr.getRole().getCode());
        }
        return out;
    }

    /** Entitlements granted directly (and not expired) plus the ones every role of the member carries. */
    private Set<String> entitlementCodes(Member m) {
        Instant now = Instant.now();
        Set<String> out = new TreeSet<>();
        for (MemberEntitlement me : m.getEntitlements()) {
            if (me.getExpiresAt() == null || me.getExpiresAt().isAfter(now)) {
                out.add(me.getEntitlement().getCode());
            }
        }
        for (MemberRole mr : m.getRoles()) {
            for (RoleEntitlement re : mr.getRole().getEntitlements()) {
                out.add(re.getEntitlement().getCode());
            }
        }
        return out;
    }

    private void requireSignInAllowed(Member m) {
        switch (m.getStatus()) {
            case ACTIVE -> { }
            case REGISTERED -> throw new DomainException(ErrorCode.AUTH_EMAIL_NOT_VERIFIED);
            case LOCKED -> throw new DomainException(ErrorCode.AUTH_ACCOUNT_LOCKED);
            case SUSPENDED -> throw new DomainException(ErrorCode.AUTH_ACCOUNT_SUSPENDED);
            case DEACTIVATED -> throw new DomainException(ErrorCode.AUTH_ACCOUNT_DEACTIVATED);
        }
    }

    private String issueMemberToken(Member m, MemberTokenTokenType type, java.time.Duration ttl) {
        String raw = TokenCodec.newToken();
        MemberToken t = new MemberToken();
        t.setMember(m);
        t.setTokenType(type);
        t.setTokenHash(TokenCodec.sha256(raw));
        t.setExpiresAt(Instant.now().plus(ttl));
        memberTokens.save(t);
        return raw;
    }

    /** Marks earlier unused tokens of the type as used so that only the newest one works. */
    private void closeOpenTokens(Member m, MemberTokenTokenType type) {
        Instant now = Instant.now();
        memberTokens.findByMemberIdAndTokenType(m.getId(), type).stream()
                .filter(t -> t.getUsedAt() == null)
                .forEach(t -> t.setUsedAt(now));
    }

    private MemberToken usableToken(String raw, MemberTokenTokenType type) {
        MemberToken t = memberTokens.findByTokenHash(TokenCodec.sha256(raw))
                .filter(x -> x.getTokenType() == type)
                .orElseThrow(() -> new DomainException(ErrorCode.AUTH_TOKEN_INVALID));
        if (t.getUsedAt() != null) {
            throw new DomainException(ErrorCode.AUTH_TOKEN_ALREADY_USED);
        }
        if (!t.getExpiresAt().isAfter(Instant.now())) {
            throw new DomainException(ErrorCode.AUTH_TOKEN_EXPIRED);
        }
        return t;
    }

    private void revokeAllSessions(UUID memberId, Instant now) {
        sessions.findByMemberIdAndRevokedAtIsNullAndExpiresAtAfter(memberId, now)
                .forEach(s -> s.setRevokedAt(now));
    }

    private String dummyHash() {
        String h = dummyHash;
        if (h == null) {
            h = passwordEncoder.encode("not-a-real-password");
            dummyHash = h;
        }
        return h;
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
