package com.bookworm.app;

import com.bookworm.payment.infrastructure.port.SimulatedPaymentGateway;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Autowired;

/** Builders shared by the shop tests: members, published books, shipping set-up, orders and payments. */
abstract class ShopSupport extends ApiTestBase {

    static final String PINCODE = "560001";
    static final String PASSWORD = "Str0ng!Passw0rd";
    private static boolean shippingReady;

    @Autowired SimulatedPaymentGateway gateway;

    record Member(UUID id, String email, String token, UUID guestSessionId) {
        Map<String, String> auth() {
            return Api.bearer(token);
        }
    }

    record Listing(UUID bookId, UUID editionId, UUID authorId, UUID publisherId, UUID categoryId, String title) {
    }

    // ---- members -----------------------------------------------------------------------------------------------

    /** Registers, verifies and logs in. A guest session, when given, is merged by the login. */
    Member newMember(Api.Res guestSession) {
        String email = "reader." + unique() + "@example.com";
        Map<String, Object> reg = new java.util.LinkedHashMap<>(Map.of("email", email, "password", PASSWORD,
                "firstName", "Reader", "acceptTerms", true));
        Api.Res registered = api.post("/auth/register", reg, Map.of());
        check(registered, 201);
        check(api.post("/auth/email-verifications", Map.of("token", notifier.verification.get(email)), Map.of()), 204);
        Map<String, Object> login = new java.util.LinkedHashMap<>(Map.of("email", email, "password", PASSWORD));
        if (guestSession != null) {
            login.put("guestSessionId", guestSession.text("/guestSessionId"));
        }
        Api.Res session = check(api.post("/auth/login", login, Map.of()), 200);
        return new Member(registered.uuid("/memberId"), email, session.text("/accessToken"), null);
    }

    Member newMember() {
        return newMember(null);
    }

    Map<String, String> manager() {
        return Api.bearer(staff("CATALOG_MANAGER"));
    }

    // ---- catalogue ---------------------------------------------------------------------------------------------

    static String isbn13() {
        String d = "978" + String.format("%09d", ThreadLocalRandom.current().nextLong(1_000_000_000L));
        int sum = 0;
        for (int i = 0; i < 12; i++) {
            sum += (d.charAt(i) - '0') * (i % 2 == 0 ? 1 : 3);
        }
        return d + (10 - sum % 10) % 10;
    }

    Map<String, Object> money(String amount) {
        return Map.of("amount", amount, "currency", "INR");
    }

    /** A published book with one edition of the given format. */
    Listing publish(String format, String price) {
        String u = unique();
        Api.Res publisher = check(api.post("/publishers", Map.of("name", "Publisher " + u), manager()), 201);
        Api.Res author = check(api.post("/authors", Map.of("displayName", "Author " + u), manager()), 201);
        Api.Res category = check(api.post("/categories", Map.of("name", "Category " + u), manager()), 201);
        String title = "Zebra " + u;
        Api.Res book = check(api.post("/books", Map.of("title", title, "publisherId", publisher.text("/id"),
                "authorIds", List.of(author.text("/id")), "categoryIds", List.of(category.text("/id")),
                "primaryCategoryId", category.text("/id"),
                "coverImageUrl", "https://img.example.com/" + u + ".jpg"), manager()), 201);
        Map<String, Object> edition = new java.util.LinkedHashMap<>(Map.of("formatCode", format, "languageCode", "en",
                "isbn13", isbn13(), "initialPrice", money(price)));
        if (!"EBOOK".equals(format)) {
            edition.put("weightGrams", 400);
        }
        Api.Res created = check(api.post("/books/" + book.text("/id") + "/editions", edition, manager()), 201);
        check(api.post("/books/" + book.text("/id") + "/publish", null,
                Api.plus(manager(), "If-Match", book.etag())), 200);
        return new Listing(book.uuid("/id"), created.uuid("/id"), author.uuid("/id"), publisher.uuid("/id"),
                category.uuid("/id"), title);
    }

    // ---- shipping set-up ---------------------------------------------------------------------------------------

    static JsonNode find(Api.Res page, String field, String value) {
        for (JsonNode n : page.json().get("content")) {
            if (value.equals(n.path(field).asText())) {
                return n;
            }
        }
        return null;
    }

    /** Zone for the pincode, carrier and a rate card with one STANDARD rule; created once. */
    synchronized void ensureShipping() {
        if (shippingReady) {
            return;
        }
        fixtures.postalArea(PINCODE);
        Map<String, String> platform = Api.bearer(staff("PLATFORM_ADMIN"));
        Api.Res zones = check(api.get("/shipping-zones?size=100", platform), 200);
        JsonNode zone = find(zones, "code", "HZONE");
        UUID zoneId;
        if (zone == null) {
            Api.Res created = check(api.post("/shipping-zones", Map.of("code", "HZONE", "name", "Harness zone"), platform), 201);
            zoneId = created.uuid("/id");
            check(api.put("/shipping-zones/" + zoneId + "/postal-areas", Map.of("pincodes", List.of(PINCODE)),
                    platform), 200);
        } else {
            zoneId = UUID.fromString(zone.get("id").asText());
        }
        if (find(check(api.get("/carriers?size=100", platform), 200), "code", "HCARR") == null) {
            check(api.post("/carriers", Map.of("code", "HCARR", "name", "Harness carrier", "status", "ACTIVE",
                    "trackingUrlTemplate", "https://track.example.com/{trackingNumber}"), platform), 201);
        }
        Map<String, String> storeAdmin = Api.bearer(staff("STORE_ADMIN"));
        Api.Res cards = check(api.get("/rate-cards?size=100", storeAdmin), 200);
        if (find(cards, "name", "Harness card") == null) {
            Api.Res card = check(api.post("/rate-cards", Map.of("name", "Harness card", "currencyCode", "INR",
                    "validFrom", "2020-01-01", "status", "ACTIVE"), storeAdmin), 201);
            check(api.post("/rate-cards/" + card.text("/id") + "/rules", Map.of("zoneId", zoneId.toString(),
                    "shippingMethodCode", "STANDARD", "minWeightGrams", 0, "maxWeightGrams", 100000,
                    "price", money("49.00"), "slaMinDays", 2, "slaMaxDays", 4), storeAdmin), 201);
        }
        shippingReady = true;
    }

    // ---- orders and payments -----------------------------------------------------------------------------------

    /** Cart, checkout and place order for one edition. {@code shipping} adds an address and the STANDARD method. */
    Api.Res placeOrder(Member member, UUID editionId, int quantity, boolean shipping) {
        check(api.post("/cart/items", Map.of("editionId", editionId.toString(), "quantity", quantity), member.auth()), 201);
        Api.Res session = check(api.post("/checkout-sessions", null, member.auth()), 201);
        String path = "/checkout-sessions/" + session.text("/id");
        if (shipping) {
            UUID address = fixtures.address(member.id(), fixtures.postalArea(PINCODE));
            check(api.put(path + "/shipping-address", Map.of("addressId", address.toString()), member.auth()), 200);
            check(api.put(path + "/shipping-method", Map.of("shippingMethodCode", "STANDARD"), member.auth()), 200);
        }
        return check(api.post(path + "/place-order", Map.of("acceptTerms", true),
                Api.plus(member.auth(), "Idempotency-Key", UUID.randomUUID().toString())), 201);
    }

    /** Initiates a payment and confirms it with a valid gateway signature. Returns the confirmed payment. */
    Api.Res pay(Member member, UUID orderId, String method) {
        Api.Res initiated = check(api.post("/orders/" + orderId + "/payments", Map.of("method", method),
                Api.plus(member.auth(), "Idempotency-Key", UUID.randomUUID().toString())), 201);
        JsonNode payment = initiated.json().at("/payments/0");
        String orderRef = payment.at("/gateway/gatewayOrderRef").asText();
        String paymentRef = "pay_" + unique();
        return check(api.post("/payments/" + payment.get("id").asText() + "/confirmations",
                Map.of("gatewayOrderRef", orderRef, "gatewayPaymentRef", paymentRef,
                        "signature", gateway.sign(orderRef + "|" + paymentRef)), member.auth()), 200);
    }

    static String hmacHex(String secret, String body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Fails with the response body in the message when the status is not the expected one. */
    static Api.Res check(Api.Res r, int status) {
        org.assertj.core.api.Assertions.assertThat(r.status())
                .as("%s %s", r.raw().getStatus(), r.json()).isEqualTo(status);
        return r;
    }
}
