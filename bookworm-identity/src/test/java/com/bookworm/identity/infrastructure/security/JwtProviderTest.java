package com.bookworm.identity.infrastructure.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bookworm.common.error.DomainException;
import com.bookworm.common.error.ErrorCode;
import com.bookworm.identity.application.port.AccessTokenIssuer.IssuedToken;
import com.bookworm.identity.config.AuthProperties;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import com.nimbusds.jwt.SignedJWT;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class JwtProviderTest {

    private static final String SECRET = "unit-test-secret-that-is-at-least-32-bytes";
    private static final Instant NOW = Instant.parse("2026-07-21T10:00:00Z");
    private static final UUID MEMBER = UUID.fromString("11111111-2222-3333-4444-555555555555");

    private static AuthProperties props(String secret, String issuer) {
        return new AuthProperties(secret, issuer, Duration.ofMinutes(15), Duration.ofDays(30), Duration.ofDays(30),
                Duration.ofHours(24), Duration.ofHours(1), 5, Duration.ofMinutes(15), false);
    }

    private static JwtProvider providerAt(Instant now) {
        return new JwtProvider(props(SECRET, "bookworm"), Clock.fixed(now, ZoneOffset.UTC));
    }

    private static void assertRejected(JwtProvider provider, String token) {
        assertThatThrownBy(() -> provider.parse(token))
                .isInstanceOfSatisfying(DomainException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.UNAUTHENTICATED));
    }

    /** A token signed with the given key, so a test can change one claim at a time. */
    private static String signed(String secret, JWTClaimsSet claims) throws Exception {
        SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        jwt.sign(new MACSigner(secret.getBytes()));
        return jwt.serialize();
    }

    private static JWTClaimsSet.Builder claims() {
        return new JWTClaimsSet.Builder().issuer("bookworm").subject(MEMBER.toString())
                .expirationTime(Date.from(NOW.plusSeconds(60))).claim("roles", List.of("SUPPORT"));
    }

    @Test
    void issuedTokenCarriesTheMemberRolesAndExpiry() {
        JwtProvider provider = providerAt(NOW);

        IssuedToken token = provider.issue(MEMBER, List.of("SUPPORT", "CUSTOMER"));
        JwtProvider.Claims claims = provider.parse(token.value());

        assertThat(token.expiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(15)));
        assertThat(claims.memberId()).isEqualTo(MEMBER);
        assertThat(claims.roles()).containsExactly("CUSTOMER", "SUPPORT");
        assertThat(claims.expiresAt()).isEqualTo(token.expiresAt());
    }

    @Test
    void tokenIsValidUntilItsExpiryInstant() {
        String token = providerAt(NOW).issue(MEMBER, List.of()).value();

        assertThat(providerAt(NOW.plus(Duration.ofMinutes(15)).minusSeconds(1)).parse(token).memberId()).isEqualTo(MEMBER);
        assertRejected(providerAt(NOW.plus(Duration.ofMinutes(15))), token);
        assertRejected(providerAt(NOW.plus(Duration.ofDays(1))), token);
    }

    @Test
    void tokenSignedWithAnotherKeyIsRejected() throws Exception {
        assertRejected(providerAt(NOW), signed("another-secret-that-is-also-32-bytes-long", claims().build()));
    }

    @Test
    void tokenFromAnotherIssuerIsRejected() throws Exception {
        assertRejected(providerAt(NOW), signed(SECRET, claims().issuer("someone-else").build()));
    }

    @Test
    void tokenWithTamperedPayloadIsRejected() {
        String[] parts = providerAt(NOW).issue(MEMBER, List.of("CUSTOMER")).value().split("\\.");
        String forgedPayload = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(
                ("{\"iss\":\"bookworm\",\"sub\":\"" + MEMBER + "\",\"exp\":" + NOW.plusSeconds(60).getEpochSecond()
                        + ",\"roles\":[\"PLATFORM_ADMIN\"]}").getBytes());

        assertRejected(providerAt(NOW), parts[0] + "." + forgedPayload + "." + parts[2]);
    }

    @Test
    void unsignedTokenIsRejected() {
        assertRejected(providerAt(NOW), new PlainJWT(claims().build()).serialize());
    }

    @Test
    void tokenWithoutExpiryIsRejected() throws Exception {
        assertRejected(providerAt(NOW), signed(SECRET, new JWTClaimsSet.Builder().issuer("bookworm")
                .subject(MEMBER.toString()).build()));
    }

    @Test
    void tokenWithANonUuidSubjectIsRejected() throws Exception {
        assertRejected(providerAt(NOW), signed(SECRET, claims().subject("not-a-uuid").build()));
    }

    @Test
    void tokenWithoutRolesHasNone() throws Exception {
        String token = signed(SECRET, new JWTClaimsSet.Builder().issuer("bookworm").subject(MEMBER.toString())
                .expirationTime(Date.from(NOW.plusSeconds(60))).build());

        assertThat(providerAt(NOW).parse(token).roles()).isEmpty();
    }

    @Test
    void garbageIsRejected() {
        JwtProvider provider = providerAt(NOW);
        assertRejected(provider, "");
        assertRejected(provider, "garbage");
        assertRejected(provider, "a.b.c");
    }

    @Test
    void aMissingOrShortSecretStopsTheApplicationFromStarting() {
        assertThatThrownBy(() -> new JwtProvider(props(null, "bookworm")))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("bookworm.auth.jwt-secret");
        assertThatThrownBy(() -> new JwtProvider(props("short", "bookworm")))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("32 bytes");
    }
}
