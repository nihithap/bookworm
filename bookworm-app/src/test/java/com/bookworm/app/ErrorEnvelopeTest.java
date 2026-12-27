package com.bookworm.app;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;

/** Every failure answers with an RFC 9457 problem document and the status the spec promises. */
class ErrorEnvelopeTest extends ApiTestBase {

    private Map<String, String> manager() {
        return Api.bearer(staff("CATALOG_MANAGER"));
    }

    private Api.Res createAuthor(String name) {
        return api.post("/authors", Map.of("displayName", name), manager());
    }

    private void assertEnvelope(Api.Res r, int status, String code) {
        assertThat(r.status()).as(r.json().toString()).isEqualTo(status);
        assertThat(r.header("Content-Type")).startsWith("application/problem+json");
        assertThat(r.text("/code")).isEqualTo(code);
        assertThat(r.json().get("status").asInt()).isEqualTo(status);
        assertThat(r.text("/type")).isEqualTo("urn:problem-type:bookworm:" + code.toLowerCase().replace('_', '-'));
        assertThat(r.text("/title")).isNotBlank();
        assertThat(r.text("/detail")).isNotBlank().isEqualTo(r.text("/message"));
        assertThat(r.text("/instance")).startsWith("/api/v1/").isEqualTo(r.text("/path"));
        assertThat(r.text("/timestamp")).isNotBlank();
        assertThat(r.text("/correlationId")).isNotBlank();
    }

    @Test
    void fieldValidationListsEveryBrokenField() {
        Api.Res r = api.post("/authors", Map.of("slug", "Not A Slug"), manager());
        assertEnvelope(r, 400, "VALIDATION_FAILED");
        assertThat(r.json().get("details").findValuesAsText("field")).contains("displayName", "slug");
    }

    @Test
    void unknownPropertyIsRejected() {
        assertEnvelope(api.post("/authors", Map.of("displayName", "X", "bogus", 1), manager()), 400, "VALIDATION_FAILED");
    }

    @Test
    void malformedJsonIsRejected() {
        assertEnvelope(api.sendRaw(HttpMethod.POST, "/authors", "{not json", MediaType.APPLICATION_JSON, manager()),
                400, "MALFORMED_REQUEST");
    }

    @Test
    void wrongContentTypeIs415() {
        assertEnvelope(api.sendRaw(HttpMethod.POST, "/authors", "displayName=x", MediaType.TEXT_PLAIN, manager()),
                415, "UNSUPPORTED_MEDIA_TYPE");
    }

    @Test
    void missingTokenIs401() {
        assertEnvelope(api.post("/authors", Map.of("displayName", "X"), Map.of()), 401, "UNAUTHENTICATED");
        assertEnvelope(api.post("/authors", Map.of("displayName", "X"), Api.bearer("garbage")), 401, "UNAUTHENTICATED");
    }

    @Test
    void memberWithoutRoleIs403() {
        assertEnvelope(api.post("/authors", Map.of("displayName", "X"), Api.bearer(staff())), 403, "FORBIDDEN");
    }

    @Test
    void unknownResourceIs404() {
        assertEnvelope(api.get("/authors/" + java.util.UUID.randomUUID()), 404, "RESOURCE_NOT_FOUND");
    }

    @Test
    void queryParametersAreValidatedAgainstTheSpec() {
        assertEnvelope(api.get("/authors?size=1000"), 400, "VALIDATION_FAILED");
        assertEnvelope(api.get("/authors?page=-1"), 400, "VALIDATION_FAILED");
        assertEnvelope(api.get("/authors?q=a"), 400, "VALIDATION_FAILED");
        assertEnvelope(api.get("/authors?sort=bogus,asc"), 400, "VALIDATION_FAILED");
        assertEnvelope(api.get("/authors/not-a-uuid"), 400, "VALIDATION_FAILED");
        assertEnvelope(api.get("/search/suggestions"), 400, "VALIDATION_FAILED");
        assertEnvelope(api.get("/books?format=PDF"), 400, "VALIDATION_FAILED");
        assertEnvelope(api.get("/books?status=NOPE"), 400, "VALIDATION_FAILED");
    }

    @Test
    void optimisticLockingNeedsIfMatch() {
        Api.Res created = createAuthor("Lock " + unique());
        assertThat(created.status()).isEqualTo(201);
        assertThat(created.header("ETag")).isEqualTo(created.etag());
        assertThat(created.header("Location")).isEqualTo("/api/v1/authors/" + created.text("/id"));
        String path = "/authors/" + created.text("/id");
        Map<String, Object> body = Map.of("displayName", "Renamed " + unique());

        assertEnvelope(api.put(path, body, manager()), 428, "PRECONDITION_REQUIRED");
        assertEnvelope(api.put(path, body, Api.plus(manager(), "If-Match", "abc")), 400, "VALIDATION_FAILED");
        Api.Res ok = api.put(path, body, Api.plus(manager(), "If-Match", created.etag()));
        assertThat(ok.status()).isEqualTo(200);
        assertThat(ok.number("/version")).isEqualTo(created.number("/version") + 1);
        assertEnvelope(api.put(path, body, Api.plus(manager(), "If-Match", created.etag())), 409, "VERSION_CONFLICT");
        assertEnvelope(api.delete(path, Api.plus(manager(), "If-Match", created.etag())), 409, "VERSION_CONFLICT");
        assertThat(api.delete(path, Api.plus(manager(), "If-Match", ok.etag())).status()).isEqualTo(204);
        assertEnvelope(api.get(path), 404, "RESOURCE_NOT_FOUND");
    }

    @Test
    void correlationIdIsEchoedOrGenerated() {
        Api.Res echoed = api.get("/authors/" + java.util.UUID.randomUUID(), Map.of("X-Correlation-Id", "trace-42"));
        assertThat(echoed.header("X-Correlation-Id")).isEqualTo("trace-42");
        assertThat(echoed.text("/correlationId")).isEqualTo("trace-42");
        assertThat(api.get("/authors").header("X-Correlation-Id")).isNotBlank();
    }

    @Test
    void webhooksRejectUnknownProvidersAndMalformedBodies() {
        Api.Res r = api.sendRaw(HttpMethod.POST, "/payments/webhooks/NOPE-GW", "{\"event\":\"x\"}",
                MediaType.APPLICATION_JSON, Map.of("X-Signature", "bad"));
        assertThat(r.status()).isEqualTo(404);
        assertThat(r.text("/code")).isEqualTo("PAYMENT_GATEWAY_NOT_FOUND");
        assertThat(api.sendRaw(HttpMethod.POST, "/shipping/webhooks/nobody", "not json", MediaType.APPLICATION_JSON,
                Map.of("X-Signature", "bad")).text("/code")).isEqualTo("MALFORMED_REQUEST");
    }
}
