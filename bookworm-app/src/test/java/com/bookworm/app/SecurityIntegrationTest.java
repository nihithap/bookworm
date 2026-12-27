package com.bookworm.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import com.nimbusds.jwt.SignedJWT;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

/** The URL authorization rules, the JWT checks and the shape of the 401 and 403 answers, end to end over HTTP. */
class SecurityIntegrationTest extends ShopSupport {

    private static final String SECRET = "test-only-jwt-secret-at-least-32-bytes-long";
    private static final List<String> STAFF = List.of("STORE_ADMIN", "CATALOG_MANAGER", "SUPPORT", "MODERATOR",
            "PLATFORM_ADMIN");

    private enum Outcome { UNAUTHORIZED, FORBIDDEN, ALLOWED }

    private record Rule(HttpMethod method, String path, Outcome anonymous, Outcome guest, Outcome customer,
                        Outcome admin) {
    }

    private static Rule rule(HttpMethod method, String path, Outcome anonymous, Outcome guest, Outcome customer,
                             Outcome admin) {
        return new Rule(method, path, anonymous, guest, customer, admin);
    }

    // ---- GUEST / CUSTOMER / ADMIN across the URL rules ----

    @Test
    void roleMatrix() {
        Outcome no = Outcome.UNAUTHORIZED;
        Outcome forbidden = Outcome.FORBIDDEN;
        Outcome ok = Outcome.ALLOWED;
        UUID any = UUID.randomUUID();
        List<Rule> rules = List.of(
                // public
                rule(HttpMethod.GET, "/authors", ok, ok, ok, ok),
                rule(HttpMethod.GET, "/categories", ok, ok, ok, ok),
                rule(HttpMethod.POST, "/payments/webhooks/NOPE-GW", ok, ok, ok, ok),
                // guest or member
                rule(HttpMethod.GET, "/cart", no, ok, ok, ok),
                // members only: a guest is not signed in, so it is 401, not 403
                rule(HttpMethod.GET, "/orders", no, no, ok, ok),
                rule(HttpMethod.GET, "/wallet", no, no, ok, ok),
                rule(HttpMethod.POST, "/auth/logout", no, no, ok, ok),
                rule(HttpMethod.POST, "/cart/merge", no, no, ok, ok),
                rule(HttpMethod.POST, "/books/" + any + "/reviews", no, no, ok, ok),
                // staff only: a signed-in customer is 403
                rule(HttpMethod.POST, "/books", no, no, forbidden, ok),
                rule(HttpMethod.POST, "/authors", no, no, forbidden, ok),
                rule(HttpMethod.GET, "/carriers", no, no, forbidden, ok),
                rule(HttpMethod.GET, "/books/" + any + "/editions/" + any + "/prices", no, no, forbidden, ok),
                rule(HttpMethod.POST, "/payments/" + any + "/refunds", no, no, forbidden, ok),
                rule(HttpMethod.POST, "/reviews/" + any + "/approve", no, no, forbidden, ok),
                rule(HttpMethod.GET, "/moderation/reviews", no, no, forbidden, ok));

        Map<String, Map<String, String>> callers = Map.of(
                "anonymous", Map.of(),
                "guest", Api.guest(check(api.post("/auth/guest-sessions", null, Map.of()), 201).text("/guestToken")),
                "customer", Api.bearer(token(UUID.randomUUID(), "CUSTOMER")),
                "admin", Api.bearer(token(UUID.randomUUID(), STAFF.toArray(String[]::new))));

        for (Rule r : rules) {
            assertOutcome(r, "anonymous", callers.get("anonymous"), r.anonymous());
            assertOutcome(r, "guest", callers.get("guest"), r.guest());
            assertOutcome(r, "customer", callers.get("customer"), r.customer());
            assertOutcome(r, "admin", callers.get("admin"), r.admin());
        }
    }

    private void assertOutcome(Rule rule, String who, Map<String, String> headers, Outcome expected) {
        Api.Res res = api.send(rule.method(), rule.path(), null, headers);
        String what = who + " " + rule.method() + " " + rule.path() + " -> " + res.status() + " " + res.json();
        switch (expected) {
            case UNAUTHORIZED -> assertThat(res.status()).as(what).isEqualTo(401);
            case FORBIDDEN -> assertThat(res.status()).as(what).isEqualTo(403);
            case ALLOWED -> assertThat(res.status()).as(what).isNotIn(401, 403);
        }
    }

    // ---- the shape of the security answers ----

    @Test
    void unauthorizedAnswerIsAProblemWithABearerChallenge() {
        Api.Res res = api.get("/orders");

        assertThat(res.status()).isEqualTo(401);
        assertThat(res.header("Content-Type")).startsWith("application/problem+json");
        assertThat(res.header("WWW-Authenticate")).startsWith("Bearer");
        assertThat(res.text("/code")).isEqualTo("UNAUTHENTICATED");
        assertThat(res.text("/type")).isEqualTo("urn:problem-type:bookworm:unauthenticated");
        assertThat(res.json().get("status").asInt()).isEqualTo(401);
        assertThat(res.text("/instance")).isEqualTo("/api/v1/orders");
        assertThat(res.text("/correlationId")).isNotBlank();
    }

    @Test
    void forbiddenAnswerIsAProblem() {
        Api.Res res = api.post("/books", Map.of(), Api.bearer(token(UUID.randomUUID(), "CUSTOMER")));

        assertThat(res.status()).isEqualTo(403);
        assertThat(res.header("Content-Type")).startsWith("application/problem+json");
        assertThat(res.text("/code")).isEqualTo("FORBIDDEN");
        assertThat(res.text("/type")).isEqualTo("urn:problem-type:bookworm:forbidden");
        assertThat(res.text("/instance")).isEqualTo("/api/v1/books");
    }

    @Test
    void aStaffRoleThatDoesNotFitTheOperationIsStill403() {
        // SUPPORT passes the coarse ADMIN rule, but the controller needs CATALOG_MANAGER.
        Api.Res res = api.post("/authors", Map.of("displayName", "X"), Api.bearer(staff("SUPPORT")));

        assertThat(res.status()).isEqualTo(403);
        assertThat(res.text("/code")).isEqualTo("FORBIDDEN");
    }

    @Test
    void healthEndpointIsPublic() throws Exception {
        assertThat(mvc.perform(get("/actuator/health")).andReturn().getResponse().getStatus()).isEqualTo(200);
    }

    // ---- token validation ----

    @Test
    void validTokenIsAccepted() {
        assertThat(api.get("/wallet", Api.bearer(token(UUID.randomUUID()))).status()).isNotIn(401, 403);
    }

    @Test
    void expiredTokenIsRejected() throws Exception {
        assertRejected(sign(SECRET, "bookworm", Instant.now().minusSeconds(60)));
    }

    @Test
    void tokenFromAnotherIssuerIsRejected() throws Exception {
        assertRejected(sign(SECRET, "someone-else", Instant.now().plusSeconds(600)));
    }

    @Test
    void tokenSignedWithAnotherKeyIsRejected() throws Exception {
        assertRejected(sign("another-secret-that-is-also-32-bytes-long!", "bookworm", Instant.now().plusSeconds(600)));
    }

    @Test
    void tamperedPayloadIsRejected() {
        String[] parts = token(UUID.randomUUID(), "CUSTOMER").split("\\.");
        String payload = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8)
                .replace("CUSTOMER", "PLATFORM_ADMIN");
        String forged = parts[0] + "." + Base64.getUrlEncoder().withoutPadding()
                .encodeToString(payload.getBytes(StandardCharsets.UTF_8)) + "." + parts[2];

        assertThat(payload).contains("PLATFORM_ADMIN");
        assertRejected(forged);
    }

    @Test
    void unsignedTokenIsRejected() {
        JWTClaimsSet claims = new JWTClaimsSet.Builder().issuer("bookworm").subject(UUID.randomUUID().toString())
                .expirationTime(Date.from(Instant.now().plusSeconds(600))).claim("roles", STAFF).build();

        assertRejected(new PlainJWT(claims).serialize());
    }

    @Test
    void garbageAndNonBearerHeadersAreRejected() {
        assertRejected("not-a-jwt");
        Api.Res basic = api.get("/wallet", Api.h("Authorization", "Basic dXNlcjpwdw=="));
        assertThat(basic.status()).isEqualTo(401);
        assertThat(basic.text("/code")).isEqualTo("UNAUTHENTICATED");
    }

    @Test
    void unknownGuestTokenIsRejected() {
        Api.Res res = api.get("/cart", Api.guest("no-such-guest-token"));

        assertThat(res.status()).isEqualTo(401);
        assertThat(res.text("/code")).isEqualTo("CART_GUEST_SESSION_INVALID");
    }

    @Test
    void staleTokenDoesNotBreakEndpointsThatIgnoreTheCaller() throws Exception {
        String expired = sign(SECRET, "bookworm", Instant.now().minusSeconds(60));

        assertThat(api.get("/categories", Api.bearer(expired)).status()).isEqualTo(200);
    }

    @Test
    void staleTokenIsStillAnErrorWhereTheCallerIsPersonalised() throws Exception {
        String expired = sign(SECRET, "bookworm", Instant.now().minusSeconds(60));

        assertThat(api.get("/authors", Api.bearer(expired)).status()).isEqualTo(401);
    }

    private void assertRejected(String token) {
        Api.Res res = api.get("/wallet", Api.bearer(token));

        assertThat(res.status()).as(res.json().toString()).isEqualTo(401);
        assertThat(res.header("Content-Type")).startsWith("application/problem+json");
        assertThat(res.text("/code")).isEqualTo("UNAUTHENTICATED");
    }

    private static String sign(String secret, String issuer, Instant expires) throws Exception {
        JWTClaimsSet claims = new JWTClaimsSet.Builder().issuer(issuer).subject(UUID.randomUUID().toString())
                .issueTime(Date.from(Instant.now().minusSeconds(120))).expirationTime(Date.from(expires))
                .claim("roles", List.of("CUSTOMER")).build();
        SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        jwt.sign(new MACSigner(secret.getBytes(StandardCharsets.UTF_8)));
        return jwt.serialize();
    }
}
