package com.bookworm.app;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.Test;

/** Carriers, shipping zones, rate cards and rules (staff), and the shipping quotes shoppers get from them. */
class ShippingAdminApiTest extends ShopSupport {

    private Map<String, String> platform() {
        return Api.bearer(staff("PLATFORM_ADMIN"));
    }

    private Map<String, String> storeAdmin() {
        return Api.bearer(staff("STORE_ADMIN"));
    }

    private static String code() {
        return "T" + unique().toUpperCase();
    }

    private static String freeDate() {
        return LocalDate.of(2300, 1, 1).plusDays(ThreadLocalRandom.current().nextInt(300_000)).toString();
    }

    private static String pincode() {
        return String.valueOf(700_000 + ThreadLocalRandom.current().nextInt(200_000));
    }

    private static void assertCode(Api.Res r, int status, String code) {
        assertThat(r.status()).as(r.json().toString()).isEqualTo(status);
        assertThat(r.text("/code")).isEqualTo(code);
    }

    private static Map<String, String> ifMatch(Map<String, String> auth, Api.Res current) {
        return Api.plus(auth, "If-Match", current.etag());
    }

    // ---- carriers ----

    @Test
    void carrierLifecycle() {
        String code = code();
        Map<String, Object> body = Map.of("code", code, "name", "Carrier " + code, "status", "ACTIVE",
                "trackingUrlTemplate", "https://track.example.com/{trackingNumber}");

        Api.Res created = check(api.post("/carriers", body, platform()), 201);
        assertThat(created.header("Location")).isEqualTo("/api/v1/carriers/" + created.text("/id"));
        assertCode(api.post("/carriers", body, platform()), 409, "CARRIER_CODE_ALREADY_EXISTS");
        assertThat(api.post("/carriers", body, storeAdmin()).status()).isEqualTo(403);
        assertThat(api.post("/carriers", Map.of("code", code(), "name", "Bad",
                "trackingUrlTemplate", "http://insecure/{trackingNumber}"), platform()).status()).isEqualTo(400);

        Api.Res listed = check(api.get("/carriers?status=ACTIVE&size=100", storeAdmin()), 200);
        assertThat(find(listed, "code", code)).isNotNull();

        Map<String, Object> renamed = Map.of("code", code, "name", "Renamed " + code, "status", "INACTIVE");
        String path = "/carriers/" + created.text("/id");
        Api.Res updated = check(api.put(path, renamed, ifMatch(platform(), created)), 200);
        assertThat(updated.text("/name")).isEqualTo("Renamed " + code);
        assertThat(updated.text("/status")).isEqualTo("INACTIVE");
        assertCode(api.put(path, renamed, ifMatch(platform(), created)), 409, "VERSION_CONFLICT");

        Api.Res other = check(api.post("/carriers", Map.of("code", code(), "name", "Other"), platform()), 201);
        assertCode(api.put(path, Map.of("code", other.text("/code"), "name", "Clash"), ifMatch(platform(), updated)),
                409, "CARRIER_CODE_ALREADY_EXISTS");

        assertThat(api.delete(path, ifMatch(platform(), updated)).status()).isEqualTo(204);
        assertThat(find(check(api.get("/carriers?size=100", platform()), 200), "code", code)).isNull();
    }

    // ---- shipping zones ----

    @Test
    void zoneLifecycleAndPostalAreas() {
        String code = code();
        Api.Res zone = check(api.post("/shipping-zones", Map.of("code", code, "name", "Zone " + code), platform()), 201);
        String path = "/shipping-zones/" + zone.text("/id");
        assertCode(api.post("/shipping-zones", Map.of("code", code, "name", "Again"), platform()), 409,
                "ZONE_CODE_ALREADY_EXISTS");
        assertThat(api.post("/shipping-zones", Map.of("code", code(), "name", "No"), storeAdmin()).status())
                .isEqualTo(403);

        String known = pincode();
        fixtures.postalArea(known);
        assertCode(api.put(path + "/postal-areas", Map.of("pincodes", List.of("100999")), platform()), 422,
                "ZONE_POSTAL_AREA_NOT_FOUND");
        check(api.put(path + "/postal-areas", Map.of("pincodes", List.of(known)), platform()), 200);

        Api.Res rival = check(api.post("/shipping-zones", Map.of("code", code(), "name", "Rival"), platform()), 201);
        assertCode(api.put("/shipping-zones/" + rival.text("/id") + "/postal-areas", Map.of("pincodes", List.of(known)),
                platform()), 409, "ZONE_POSTAL_AREA_CONFLICT");
        check(api.put(path + "/postal-areas", Map.of("pincodes", List.of()), platform()), 200);
        check(api.put("/shipping-zones/" + rival.text("/id") + "/postal-areas", Map.of("pincodes", List.of(known)),
                platform()), 200);

        Api.Res current = check(api.get("/shipping-zones?size=100", storeAdmin()), 200);
        assertThat(find(current, "code", code)).isNotNull();
        Api.Res renamed = check(api.put(path, Map.of("code", code, "name", "Renamed"), ifMatch(platform(), zone)), 200);
        assertCode(api.put(path, Map.of("code", code, "name", "Stale"), ifMatch(platform(), zone)), 409, "VERSION_CONFLICT");
        assertCode(api.put(path, Map.of("code", rival.text("/code"), "name", "Clash"), ifMatch(platform(), renamed)), 409,
                "ZONE_CODE_ALREADY_EXISTS");
        assertThat(api.delete(path, ifMatch(platform(), renamed)).status()).isEqualTo(204);
        assertThat(find(check(api.get("/shipping-zones?size=100", platform()), 200), "code", code)).isNull();
    }

    // ---- rate cards and rules ----

    private Map<String, Object> rule(String zoneId, int min, int max) {
        return Map.of("zoneId", zoneId, "shippingMethodCode", "STANDARD", "minWeightGrams", min, "maxWeightGrams", max,
                "price", money("40.00"), "slaMinDays", 1, "slaMaxDays", 3);
    }

    @Test
    void rateCardAndRuleLifecycle() {
        Map<String, String> admin = storeAdmin();
        String from = freeDate();
        Map<String, Object> cardBody = Map.of("name", "Card " + unique(), "currencyCode", "INR", "validFrom", from,
                "status", "ACTIVE");

        Api.Res card = check(api.post("/rate-cards", cardBody, admin), 201);
        String cardPath = "/rate-cards/" + card.text("/id");
        assertThat(card.number("/ruleCount")).isZero();
        assertCode(api.post("/rate-cards", cardBody, admin), 409, "RATE_CARD_START_ALREADY_EXISTS");
        assertCode(api.post("/rate-cards", Map.of("name", "X", "currencyCode", "ZZZ", "validFrom", freeDate()), admin),
                422, "RATE_CARD_CURRENCY_NOT_FOUND");
        assertCode(api.post("/rate-cards", Map.of("name", "X", "currencyCode", "INR", "validFrom", "2300-02-01",
                "validTo", "2300-01-01"), admin), 400, "VALIDATION_FAILED");
        assertThat(api.post("/rate-cards", cardBody, Api.bearer(staff("SUPPORT"))).status()).isEqualTo(403);
        assertCode(api.get("/rate-cards/" + UUID.randomUUID() + "/rules", admin), 404, "RESOURCE_NOT_FOUND");
        assertThat(find(check(api.get("/rate-cards?status=ACTIVE&size=100", admin), 200), "id", card.text("/id")))
                .isNotNull();

        Api.Res zone = check(api.post("/shipping-zones", Map.of("code", code(), "name", "Rule zone"), platform()), 201);
        String zoneId = zone.text("/id");

        Api.Res first = check(api.post(cardPath + "/rules", rule(zoneId, 0, 500), admin), 201);
        assertCode(api.post(cardPath + "/rules", rule(zoneId, 400, 900), admin), 409, "RATE_RULE_BAND_OVERLAP");
        Api.Res second = check(api.post(cardPath + "/rules", rule(zoneId, 500, 1000), admin), 201);
        assertCode(api.post(cardPath + "/rules", rule(zoneId, 10, 10), admin), 400, "VALIDATION_FAILED");
        Map<String, Object> inverted = new LinkedHashMap<>(rule(zoneId, 2000, 3000));
        inverted.put("slaMinDays", 5);
        assertCode(api.post(cardPath + "/rules", inverted, admin), 400, "VALIDATION_FAILED");
        assertCode(api.post(cardPath + "/rules", rule(UUID.randomUUID().toString(), 2000, 3000), admin), 422,
                "RATE_RULE_REFERENCE_NOT_FOUND");
        Map<String, Object> unknownMethod = new LinkedHashMap<>(rule(zoneId, 2000, 3000));
        unknownMethod.put("shippingMethodCode", "NOPE_METHOD");
        assertCode(api.post(cardPath + "/rules", unknownMethod, admin), 422, "RATE_RULE_REFERENCE_NOT_FOUND");
        Map<String, Object> dollars = new LinkedHashMap<>(rule(zoneId, 2000, 3000));
        dollars.put("price", Map.of("amount", "1.00", "currency", "USD"));
        assertCode(api.post(cardPath + "/rules", dollars, admin), 422, "RATE_RULE_REFERENCE_NOT_FOUND");

        Api.Res rules = check(api.get(cardPath + "/rules?zoneId=" + zoneId + "&methodCode=STANDARD", admin), 200);
        assertThat(rules.number("/totalElements")).isEqualTo(2);
        assertThat(check(api.get(cardPath + "/rules?methodCode=EXPRESS", admin), 200).number("/totalElements")).isZero();

        String rulePath = cardPath + "/rules/" + first.text("/id");
        Api.Res repriced = check(api.put(rulePath, Map.of("zoneId", zoneId, "shippingMethodCode", "STANDARD",
                "minWeightGrams", 0, "maxWeightGrams", 500, "price", money("45.00"), "slaMinDays", 1, "slaMaxDays", 4),
                ifMatch(admin, first)), 200);
        assertThat(repriced.text("/price/amount")).isEqualTo("45.00");
        assertCode(api.put(rulePath, rule(zoneId, 0, 700), ifMatch(admin, repriced)), 409, "RATE_RULE_BAND_OVERLAP");
        assertCode(api.put(rulePath, rule(zoneId, 0, 500), ifMatch(admin, first)), 409, "VERSION_CONFLICT");
        assertCode(api.put(cardPath + "/rules/" + UUID.randomUUID(), rule(zoneId, 0, 500), ifMatch(admin, first)), 404,
                "RESOURCE_NOT_FOUND");

        assertCode(api.delete("/shipping-zones/" + zoneId, ifMatch(platform(), zone)), 409, "ZONE_IN_USE");

        Api.Res cardNow = check(api.put(cardPath, Map.of("name", "Renamed card", "currencyCode", "INR", "validFrom", from),
                ifMatch(admin, card)), 200);
        assertThat(cardNow.number("/ruleCount")).isEqualTo(2);
        assertCode(api.put(cardPath, Map.of("name", "Dollar card", "currencyCode", "USD", "validFrom", from),
                ifMatch(admin, cardNow)), 400, "VALIDATION_FAILED");

        assertThat(api.delete(cardPath + "/rules/" + second.text("/id"), ifMatch(admin, second)).status()).isEqualTo(204);
        assertThat(api.delete(cardPath, ifMatch(admin, cardNow)).status()).isEqualTo(204);
        assertCode(api.get(cardPath + "/rules", admin), 404, "RESOURCE_NOT_FOUND");
        assertThat(api.delete("/shipping-zones/" + zoneId, ifMatch(platform(), zone)).status()).isEqualTo(204);
    }

    // ---- quotes ----

    @Test
    void shippingMethodsAndQuotes() {
        ensureShipping();
        Listing paperback = publish("PAPERBACK", "300.00");
        Listing ebook = publish("EBOOK", "100.00");

        Api.Res methods = check(api.get("/shipping/methods"), 200);
        assertThat(methods.json().findValuesAsText("code")).contains("STANDARD");

        Map<String, Object> request = Map.of("pincode", PINCODE,
                "items", List.of(Map.of("editionId", paperback.editionId().toString(), "quantity", 2)));
        Api.Res guest = check(api.post("/auth/guest-sessions", null, Map.of()), 201);
        Api.Res quote = check(api.post("/shipping/rate-quotes", request, Api.guest(guest.text("/guestToken"))), 200);
        assertThat(quote.number("/totalWeightGrams")).isEqualTo(800);
        assertThat(quote.json().at("/options/0/methodCode").asText()).isEqualTo("STANDARD");
        assertThat(quote.text("/options/0/price/amount")).isEqualTo("49.00");
        check(api.post("/shipping/rate-quotes", request, Api.bearer(staff())), 200);

        assertThat(api.post("/shipping/rate-quotes", request, Map.of()).status()).isEqualTo(401);
        assertCode(api.post("/shipping/rate-quotes", Map.of("items", request.get("items")), Api.bearer(staff())), 400,
                "VALIDATION_FAILED");
        assertCode(api.post("/shipping/rate-quotes", Map.of("pincode", "999999", "items", request.get("items")),
                Api.bearer(staff())), 422, "SHIPPING_NOT_SERVICEABLE");
        assertCode(api.post("/shipping/rate-quotes", Map.of("pincode", PINCODE,
                "items", List.of(Map.of("editionId", ebook.editionId().toString(), "quantity", 1))), Api.bearer(staff())),
                422, "SHIPPING_NO_PHYSICAL_ITEMS");
        assertCode(api.post("/shipping/rate-quotes", Map.of("pincode", PINCODE,
                "items", List.of(Map.of("editionId", UUID.randomUUID().toString(), "quantity", 1))), Api.bearer(staff())),
                422, "SHIPPING_ITEM_NOT_FOUND");

        Api.Res estimates = check(api.get("/shipping/delivery-estimates?pincode=" + PINCODE + "&editionIds="
                + paperback.editionId() + "," + ebook.editionId()), 200);
        assertThat(estimates.json().isArray()).isTrue();
        assertThat(estimates.json()).isNotEmpty();
        assertCode(api.get("/shipping/delivery-estimates?pincode=999999&editionIds=" + paperback.editionId()), 422,
                "SHIPPING_NOT_SERVICEABLE");
    }
}
