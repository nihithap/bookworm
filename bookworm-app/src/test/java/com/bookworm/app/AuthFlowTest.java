package com.bookworm.app;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Guest session, registration, e-mail verification, login, refresh, logout and password reset over HTTP. */
class AuthFlowTest extends ApiTestBase {

    static final String PASSWORD = "Str0ng!Passw0rd";

    private Map<String, Object> registration(String email, Object guestSessionId) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("email", email);
        m.put("password", PASSWORD);
        m.put("firstName", "Asha");
        m.put("lastName", "Rao");
        m.put("acceptTerms", true);
        if (guestSessionId != null) {
            m.put("guestSessionId", guestSessionId);
        }
        return m;
    }

    private Api.Res login(String email, String password) {
        return api.post("/auth/login", Map.of("email", email, "password", password), Map.of());
    }

    @Test
    void memberLifecycle() {
        String email = "asha." + unique() + "@example.com";

        Api.Res guest = api.post("/auth/guest-sessions", null, Map.of());
        assertThat(guest.status()).isEqualTo(201);
        assertThat(guest.text("/guestToken")).isNotBlank();
        assertThat(guest.header("Location")).isEqualTo("/api/v1/auth/guest-sessions/" + guest.text("/guestSessionId"));

        Api.Res registered = api.post("/auth/register", registration(email, guest.text("/guestSessionId")),
                Api.guest(guest.text("/guestToken")));
        assertThat(registered.status()).as(registered.json().toString()).isEqualTo(201);
        assertThat(registered.json().get("emailVerificationRequired").asBoolean()).isTrue();
        assertThat(registered.json().has("password")).isFalse();

        assertThat(api.post("/auth/register", registration(email, null), Map.of()).text("/code"))
                .isEqualTo("AUTH_EMAIL_ALREADY_REGISTERED");
        Map<String, Object> weak = registration("weak." + unique() + "@example.com", null);
        weak.put("password", "alllowercase1!");
        assertThat(api.post("/auth/register", weak, Map.of()).status()).isEqualTo(400);

        Api.Res blocked = login(email, PASSWORD);
        assertThat(blocked.status()).isEqualTo(403);
        assertThat(blocked.text("/code")).isEqualTo("AUTH_EMAIL_NOT_VERIFIED");

        String token = notifier.verification.get(email);
        assertThat(token).isNotBlank();
        assertThat(api.post("/auth/email-verifications", Map.of("token", "nope"), Map.of()).status()).isEqualTo(401);
        assertThat(api.post("/auth/email-verifications", Map.of("token", token), Map.of()).status()).isEqualTo(204);
        assertThat(api.post("/auth/email-verifications", Map.of("token", token), Map.of()).text("/code"))
                .isEqualTo("AUTH_TOKEN_ALREADY_USED");

        assertThat(login(email, "Wr0ng!Passw0rd").text("/code")).isEqualTo("AUTH_INVALID_CREDENTIALS");
        Api.Res session = login(email, PASSWORD);
        assertThat(session.status()).isEqualTo(200);
        assertThat(session.text("/tokenType")).isEqualToIgnoringCase("Bearer");
        assertThat(session.text("/member/email")).isEqualTo(email);
        assertThat(session.json().at("/member/roles").toString()).contains("CUSTOMER");

        Api.Res wallet = api.get("/wallet", Api.bearer(session.text("/accessToken")));
        assertThat(wallet.status()).as(wallet.json().toString()).isEqualTo(200);
        assertThat(api.get("/wallet", Api.guest(guest.text("/guestToken"))).status()).isEqualTo(401);

        Api.Res refreshed = api.post("/auth/token/refresh", Map.of("refreshToken", session.text("/refreshToken")), Map.of());
        assertThat(refreshed.status()).as(refreshed.json().toString()).isEqualTo(200);
        assertThat(refreshed.text("/refreshToken")).isNotEqualTo(session.text("/refreshToken"));
        assertThat(api.post("/auth/token/refresh", Map.of("refreshToken", "garbage"), Map.of()).status()).isEqualTo(401);

        assertThat(api.post("/auth/logout", Map.of("refreshToken", refreshed.text("/refreshToken")),
                Api.bearer(refreshed.text("/accessToken"))).status()).isEqualTo(204);
        assertThat(api.post("/auth/token/refresh", Map.of("refreshToken", refreshed.text("/refreshToken")), Map.of())
                .text("/code")).isEqualTo("AUTH_REFRESH_TOKEN_REVOKED");
        assertThat(api.post("/auth/logout", Map.of("refreshToken", "x"), Map.of()).status()).isEqualTo(401);

        assertThat(api.post("/auth/password-resets", Map.of("email", email), Map.of()).status()).isEqualTo(202);
        assertThat(api.post("/auth/password-resets", Map.of("email", "nobody." + unique() + "@example.com"), Map.of())
                .status()).as("unknown e-mail must not be revealed").isEqualTo(202);
        String reset = notifier.passwordReset.get(email);
        assertThat(reset).isNotBlank();
        String newPassword = "N3w!Passw0rd#2";
        assertThat(api.post("/auth/password-resets/confirm", Map.of("token", reset, "newPassword", newPassword), Map.of())
                .status()).isEqualTo(204);
        assertThat(login(email, PASSWORD).status()).isEqualTo(401);
        assertThat(login(email, newPassword).status()).isEqualTo(200);
    }
}
