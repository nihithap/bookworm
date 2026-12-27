package com.bookworm.identity.infrastructure.security;

import com.bookworm.common.error.DomainException;
import com.bookworm.common.error.ErrorCode;
import com.bookworm.identity.application.port.AccessTokenIssuer;
import com.bookworm.identity.config.AuthProperties;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Creates and checks the access tokens: HS256 JWTs whose {@code sub} is the member id and whose {@code roles}
 * claim holds the role codes. A token carries no personal data.
 *
 * <p>{@link #parse(String)} checks the algorithm, the signature, the issuer and the expiry. The roles are trusted
 * until the token expires (it lives for minutes), so a role change takes effect at the next refresh.
 */
@Slf4j
@Component
public class JwtProvider implements AccessTokenIssuer {

    /** The verified content of an access token. */
    public record Claims(UUID memberId, List<String> roles, Instant expiresAt) {
    }

    private final AuthProperties props;
    private final Clock clock;
    private final MACSigner signer;
    private final MACVerifier verifier;

    @Autowired
    public JwtProvider(AuthProperties props) {
        this(props, Clock.systemUTC());
    }

    JwtProvider(AuthProperties props, Clock clock) {
        this.props = props;
        this.clock = clock;
        byte[] key = props.jwtSecret() == null ? new byte[0] : props.jwtSecret().getBytes(StandardCharsets.UTF_8);
        if (key.length < 32) {
            throw new IllegalStateException("bookworm.auth.jwt-secret must be set and at least 32 bytes long");
        }
        try {
            this.signer = new MACSigner(key);
            this.verifier = new MACVerifier(key);
        } catch (JOSEException e) {
            throw new IllegalStateException("Invalid JWT key", e);
        }
    }

    @Override
    public IssuedToken issue(UUID memberId, Collection<String> roles) {
        Instant now = clock.instant();
        Instant exp = now.plus(props.accessTokenTtl());
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer(props.issuer())
                .subject(memberId.toString())
                .jwtID(UUID.randomUUID().toString())
                .issueTime(Date.from(now))
                .expirationTime(Date.from(exp))
                .claim("roles", roles.stream().sorted().toList())
                .build();
        try {
            SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
            jwt.sign(signer);
            return new IssuedToken(jwt.serialize(), exp);
        } catch (JOSEException e) {
            log.error("Access token signing failed", e);
            throw new DomainException(ErrorCode.INTERNAL_ERROR);
        }
    }

    /** The claims of a valid token, or {@code UNAUTHENTICATED} for a malformed, forged, foreign or expired one. */
    public Claims parse(String token) {
        try {
            SignedJWT parsed = SignedJWT.parse(token);
            if (!JWSAlgorithm.HS256.equals(parsed.getHeader().getAlgorithm()) || !parsed.verify(verifier)) {
                throw new DomainException(ErrorCode.UNAUTHENTICATED);
            }
            JWTClaimsSet claims = parsed.getJWTClaimsSet();
            Date exp = claims.getExpirationTime();
            if (exp == null || !exp.toInstant().isAfter(clock.instant()) || !props.issuer().equals(claims.getIssuer())) {
                throw new DomainException(ErrorCode.UNAUTHENTICATED);
            }
            List<String> roles = claims.getStringListClaim("roles");
            return new Claims(UUID.fromString(claims.getSubject()), roles == null ? List.of() : roles, exp.toInstant());
        } catch (ParseException | JOSEException | IllegalArgumentException | NullPointerException e) {
            log.debug("Access token rejected: {}", e.getClass().getSimpleName());
            throw new DomainException(ErrorCode.UNAUTHENTICATED);
        }
    }
}
