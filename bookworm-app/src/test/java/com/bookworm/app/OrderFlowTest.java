package com.bookworm.app;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;

/** Cart, wishlist, checkout, orders, payments, shipments, returns, refunds, wallet and digital entitlements. */
class OrderFlowTest extends ShopSupport {

    private Map<String, String> support() {
        return Api.bearer(staff("SUPPORT"));
    }

    private Map<String, String> storeAdmin() {
        return Api.bearer(staff("STORE_ADMIN"));
    }

    private static List<String> ids(Api.Res page) {
        List<String> out = new ArrayList<>();
        page.json().get("content").forEach(n -> out.add(n.get("id").asText()));
        return out;
    }

    private Api.Res guestSession() {
        return check(api.post("/auth/guest-sessions", null, Map.of()), 201);
    }

    private Api.Res addToCart(Map<String, String> headers, UUID editionId, int quantity) {
        return check(api.post("/cart/items", Map.of("editionId", editionId.toString(), "quantity", quantity), headers), 201);
    }

    /** Order paid, shipped by the store admin and marked delivered by the carrier webhook. */
    private Api.Res deliveredOrder(Member member, Listing listing) {
        ensureShipping();
        Api.Res order = placeOrder(member, listing.editionId(), 2, true);
        UUID orderId = order.uuid("/id");
        pay(member, orderId, "CARD");
        Api.Res shipment = check(api.post("/orders/" + orderId + "/shipments", Map.of("shippingMethodCode", "STANDARD",
                "items", List.of(Map.of("orderLineId", order.text("/lines/0/id"), "quantity", 2))), storeAdmin()), 201);
        String path = "/shipments/" + shipment.text("/id");
        Api.Res ready = check(api.post(path + "/ready", null, Api.plus(storeAdmin(), "If-Match", shipment.etag())), 200);
        String tracking = "TRK" + unique();
        check(api.post(path + "/handover", Map.of("carrierCode", "HCARR", "trackingNumber", tracking),
                Api.plus(storeAdmin(), "If-Match", ready.etag())), 200);
        String body = "{\"trackingNumber\":\"" + tracking + "\",\"statusCode\":\"DELIVERED\",\"occurredAt\":\""
                + Instant.now() + "\",\"location\":\"Bengaluru\",\"description\":\"Delivered\"}";
        Api.Res hook = api.sendRaw(HttpMethod.POST, "/shipping/webhooks/HCARR", body,
                MediaType.APPLICATION_JSON, Map.of("X-Signature", hmacHex("test-carrier-secret", body)));
        check(hook, 200);
        return check(api.get("/orders/" + orderId, member.auth()), 200);
    }

    // ---- cart and wishlist -------------------------------------------------------------------------------------

    @Test
    void guestCartIsMergedByLoginAndByCartMerge() {
        Listing book = publish("PAPERBACK", "250.00");
        Api.Res guest = guestSession();
        Map<String, String> guestHeaders = Api.guest(guest.text("/guestToken"));
        assertThat(check(api.get("/cart", guestHeaders), 200).json().get("items")).isEmpty();
        Api.Res cart = addToCart(guestHeaders, book.editionId(), 2);
        assertThat(cart.number("/totalQuantity")).isEqualTo(2);

        Member member = newMember(guest);
        Api.Res merged = check(api.get("/cart", member.auth()), 200);
        assertThat(merged.json().get("items")).hasSize(1);
        assertThat(merged.number("/totalQuantity")).isEqualTo(2);

        Api.Res second = guestSession();
        addToCart(Api.guest(second.text("/guestToken")), book.editionId(), 1);
        Api.Res union = check(api.post("/cart/merge", Map.of("guestSessionId", second.text("/guestSessionId")), member.auth()), 200);
        assertThat(union.json().get("items")).hasSize(1);
        assertThat(union.number("/totalQuantity")).isGreaterThanOrEqualTo(2);
        assertThat(api.get("/cart").status()).isIn(401, 400);
    }

    @Test
    void cartOperations() {
        Listing book = publish("PAPERBACK", "120.00");
        Member member = newMember();
        Api.Res cart = addToCart(member.auth(), book.editionId(), 2);
        String itemId = cart.text("/items/0/id");
        assertThat(cart.text("/subtotal/amount")).isEqualTo("240.00");

        assertThat(api.post("/cart/items", Map.of("editionId", book.editionId().toString(), "quantity", 0), member.auth())
                .status()).isEqualTo(400);

        Api.Res patched = check(api.patch("/cart/items/" + itemId, Map.of("quantity", 3), member.auth()), 200);
        assertThat(patched.number("/totalQuantity")).isEqualTo(3);
        Api.Res summary = check(api.get("/cart/summary", member.auth()), 200);
        assertThat(summary.number("/totalQuantity")).isEqualTo(3);
        assertThat(summary.number("/lineCount")).isEqualTo(1);
        check(api.post("/cart/refresh-prices", null, member.auth()), 200);

        Api.Res removed = check(api.delete("/cart/items/" + itemId, member.auth()), 200);
        assertThat(removed.json().get("items")).isEmpty();
        addToCart(member.auth(), book.editionId(), 1);
        check(api.delete("/cart/items", member.auth()), 204);
        assertThat(check(api.get("/cart", member.auth()), 200).json().get("items")).isEmpty();
    }

    @Test
    void wishlist() {
        Listing book = publish("PAPERBACK", "180.00");
        Member member = newMember();
        Api.Res added = check(api.post("/wishlist/items", Map.of("bookId", book.bookId().toString()), member.auth()), 201);
        assertThat(api.post("/wishlist/items", Map.of("bookId", book.bookId().toString()), member.auth()).status())
                .isEqualTo(409);
        Api.Res list = check(api.get("/wishlist", member.auth()), 200);
        assertThat(list.number("/itemCount")).isEqualTo(1);

        Api.Res cart = check(api.post("/wishlist/items/" + added.text("/id") + "/move-to-cart",
                Map.of("editionId", book.editionId().toString(), "quantity", 1, "removeFromWishlist", true), member.auth()), 200);
        assertThat(cart.number("/totalQuantity")).isEqualTo(1);
        assertThat(check(api.get("/wishlist", member.auth()), 200).number("/itemCount")).isZero();

        Api.Res again = check(api.post("/wishlist/items", Map.of("bookId", book.bookId().toString()), member.auth()), 201);
        check(api.delete("/wishlist/items/" + again.text("/id"), member.auth()), 204);
        check(api.post("/wishlist/items", Map.of("bookId", book.bookId().toString()), member.auth()), 201);
        check(api.delete("/wishlist/items", member.auth()), 204);
        assertThat(check(api.get("/wishlist", member.auth()), 200).number("/itemCount")).isZero();
    }

    // ---- checkout and orders -----------------------------------------------------------------------------------

    @Test
    void checkoutPlaceOrderAndCancel() {
        ensureShipping();
        Listing book = publish("PAPERBACK", "399.00");
        Member member = newMember();
        addToCart(member.auth(), book.editionId(), 1);
        Api.Res session = check(api.post("/checkout-sessions", null, member.auth()), 201);
        String path = "/checkout-sessions/" + session.text("/id");
        assertThat(session.json().get("shippingRequired").asBoolean()).isTrue();

        for (Api.Res r : List.of(api.put(path + "/coupon", Map.of("code", "NO-SUCH-COUPON"), member.auth()),
                api.put(path + "/gift-points", Map.of("points", 50), member.auth()))) {
            assertThat(r.status()).isBetween(400, 499);
            assertThat(r.text("/code")).isNotBlank();
        }
        check(api.delete(path + "/coupon", member.auth()), 200);
        check(api.delete(path + "/gift-points", member.auth()), 200);

        UUID address = fixtures.address(member.id(), fixtures.postalArea(PINCODE));
        check(api.put(path + "/shipping-address", Map.of("addressId", address.toString()), member.auth()), 200);
        Api.Res withMethod = check(api.put(path + "/shipping-method", Map.of("shippingMethodCode", "STANDARD"), member.auth()), 200);
        assertThat(withMethod.text("/selectedShippingMethod")).isEqualTo("STANDARD");
        assertThat(check(api.get(path, member.auth()), 200).text("/id")).isEqualTo(session.text("/id"));

        Api.Res noKey = api.post(path + "/place-order", Map.of("acceptTerms", true), member.auth());
        assertThat(noKey.status()).isEqualTo(428);
        Api.Res order = check(api.post(path + "/place-order", Map.of("acceptTerms", true),
                Api.plus(member.auth(), "Idempotency-Key", UUID.randomUUID().toString())), 201);
        assertThat(order.header("Location")).isEqualTo("/api/v1/orders/" + order.text("/id"));
        assertThat(order.header("ETag")).isEqualTo(order.etag());
        UUID orderId = order.uuid("/id");

        assertThat(check(api.get("/orders/" + orderId, member.auth()), 200).text("/orderNumber")).isNotBlank();
        assertThat(ids(check(api.get("/orders", member.auth()), 200))).contains(orderId.toString());
        assertThat(check(api.get("/orders/" + orderId + "/timeline", member.auth()), 200).json().get("events")).isNotEmpty();
        assertThat(api.get("/orders/" + orderId, Api.bearer(newMember().token())).status()).isEqualTo(404);
        assertThat(check(api.get("/orders/" + orderId, support()), 200).text("/id")).isEqualTo(orderId.toString());
        assertThat(ids(check(api.get("/orders", support()), 200))).contains(orderId.toString());

        // a second order is cancelled with If-Match
        Api.Res second = placeOrder(member, book.editionId(), 1, true);
        assertThat(api.post("/orders/" + second.text("/id") + "/cancel", Map.of("reason", "Changed my mind"), member.auth())
                .status()).isEqualTo(428);
        Api.Res cancelled = check(api.post("/orders/" + second.text("/id") + "/cancel", Map.of("reason", "Changed my mind"),
                Api.plus(member.auth(), "If-Match", second.etag())), 200);
        assertThat(cancelled.text("/status")).isEqualTo("CANCELLED");

        // an open checkout session can be discarded
        addToCart(member.auth(), book.editionId(), 1);
        Api.Res open = check(api.post("/checkout-sessions", null, member.auth()), 201);
        check(api.delete("/checkout-sessions/" + open.text("/id"), member.auth()), 204);
    }

    // ---- payment, shipment, return, refund ---------------------------------------------------------------------

    @Test
    void paymentThenShipmentAndDelivery() {
        ensureShipping();
        Listing book = publish("PAPERBACK", "300.00");
        Member member = newMember();
        Api.Res order = placeOrder(member, book.editionId(), 1, true);
        UUID orderId = order.uuid("/id");

        assertThat(check(api.get("/payments/methods?orderId=" + orderId, member.auth()), 200).json().isArray()).isTrue();
        String key = UUID.randomUUID().toString();
        Map<String, String> payHeaders = Api.plus(member.auth(), "Idempotency-Key", key);
        Api.Res initiated = check(api.post("/orders/" + orderId + "/payments", Map.of("method", "UPI"), payHeaders), 201);
        Api.Res replay = api.post("/orders/" + orderId + "/payments", Map.of("method", "UPI"), payHeaders);
        assertThat(replay.status()).isIn(200, 201);
        assertThat(replay.text("/payments/0/id")).isEqualTo(initiated.text("/payments/0/id"));
        assertThat(api.post("/orders/" + orderId + "/payments", Map.of("method", "UPI"), member.auth()).status())
                .isEqualTo(428);

        String paymentId = initiated.text("/payments/0/id");
        String orderRef = initiated.text("/payments/0/gateway/gatewayOrderRef");
        Api.Res bad = api.post("/payments/" + paymentId + "/confirmations", Map.of("gatewayOrderRef", orderRef,
                "gatewayPaymentRef", "pay_1", "signature", "deadbeef"), member.auth());
        assertThat(bad.status()).isEqualTo(422);
        assertThat(bad.text("/code")).isEqualTo("PAYMENT_SIGNATURE_INVALID");
        String paymentRef = "pay_" + unique();
        Api.Res captured = check(api.post("/payments/" + paymentId + "/confirmations", Map.of("gatewayOrderRef", orderRef,
                "gatewayPaymentRef", paymentRef, "signature", gateway.sign(orderRef + "|" + paymentRef)), member.auth()), 200);
        assertThat(captured.text("/status")).isEqualTo("CAPTURED");
        assertThat(check(api.get("/orders/" + orderId, member.auth()), 200).text("/status")).isEqualTo("CONFIRMED");

        Api.Res badHook = api.sendRaw(HttpMethod.POST, "/payments/webhooks/SIM", "{\"event\":\"payment.captured\"}",
                MediaType.APPLICATION_JSON, Map.of("X-Signature", "bad"));
        assertThat(badHook.status()).isEqualTo(401);
        assertThat(badHook.text("/code")).isEqualTo("PAYMENT_WEBHOOK_SIGNATURE_INVALID");
        assertThat(api.get("/payments/" + paymentId, Api.bearer(newMember().token())).status()).isEqualTo(404);
        assertThat(check(api.get("/payments/" + paymentId, support()), 200).text("/status")).isEqualTo("CAPTURED");
        assertThat(check(api.get("/orders/" + orderId + "/payments", support()), 200).json()).hasSize(1);

        assertThat(api.get("/orders/" + orderId + "/shipments", Api.bearer(newMember().token())).status()).isEqualTo(404);
        assertThat(check(api.get("/orders/" + orderId + "/shipments", member.auth()), 200).json()).isEmpty();
        assertThat(api.post("/orders/" + orderId + "/shipments", Map.of("shippingMethodCode", "STANDARD",
                "items", List.of(Map.of("orderLineId", order.text("/lines/0/id"), "quantity", 1))), member.auth()).status())
                .isEqualTo(403);
        Api.Res shipment = check(api.post("/orders/" + orderId + "/shipments", Map.of("shippingMethodCode", "STANDARD",
                "items", List.of(Map.of("orderLineId", order.text("/lines/0/id"), "quantity", 1))), storeAdmin()), 201);
        assertThat(shipment.header("Location")).isEqualTo("/api/v1/shipments/" + shipment.text("/id"));
        String path = "/shipments/" + shipment.text("/id");
        Api.Res ready = check(api.post(path + "/ready", null, Api.plus(storeAdmin(), "If-Match", shipment.etag())), 200);
        assertThat(ready.text("/status")).isEqualTo("READY_TO_SHIP");
        String tracking = "TRK" + unique();
        Api.Res shipped = check(api.post(path + "/handover", Map.of("carrierCode", "HCARR", "trackingNumber", tracking),
                Api.plus(storeAdmin(), "If-Match", ready.etag())), 200);
        assertThat(shipped.text("/status")).isEqualTo("HANDED_OVER");
        assertThat(shipped.text("/trackingUrl")).isEqualTo("https://track.example.com/" + tracking);
        assertThat(check(api.get(path + "/tracking", support()), 200).text("/trackingNumber")).isEqualTo(tracking);
        assertThat(check(api.get("/orders/" + orderId + "/shipments", support()), 200).json()).hasSize(1);
        assertThat(check(api.get("/orders/" + orderId, member.auth()), 200).text("/status")).isEqualTo("SHIPPED");

        String body = "{\"trackingNumber\":\"" + tracking + "\",\"statusCode\":\"DELIVERED\",\"occurredAt\":\""
                + Instant.now() + "\",\"location\":\"Bengaluru\",\"description\":\"Delivered\"}";
        assertThat(api.sendRaw(HttpMethod.POST, "/shipping/webhooks/HCARR", body, MediaType.APPLICATION_JSON,
                Map.of("X-Signature", "bad")).status()).isEqualTo(401);
        check(api.sendRaw(HttpMethod.POST, "/shipping/webhooks/HCARR", body, MediaType.APPLICATION_JSON,
                Map.of("X-Signature", hmacHex("test-carrier-secret", body))), 200);
        assertThat(check(api.get("/orders/" + orderId, member.auth()), 200).text("/status")).isEqualTo("DELIVERED");
        assertThat(check(api.get(path, storeAdmin()), 200).text("/status")).isEqualTo("DELIVERED");
    }

    @Test
    void returnAndRefund() {
        Listing book = publish("PAPERBACK", "500.00");
        Member member = newMember();
        Api.Res order = deliveredOrder(member, book);
        UUID orderId = order.uuid("/id");

        assertThat(check(api.get("/return-reasons"), 200).json().findValuesAsText("code")).contains("DAMAGED");
        Api.Res created = check(api.post("/orders/" + orderId + "/returns", Map.of("reasonCode", "DAMAGED",
                "comment", "Torn cover", "lines", List.of(Map.of("orderLineId", order.text("/lines/0/id"), "quantity", 1))),
                member.auth()), 201);
        String returnId = created.text("/id");
        assertThat(created.text("/status")).isEqualTo("REQUESTED");
        assertThat(api.post("/returns/" + returnId + "/approve", Map.of("note", "ok"), Api.plus(member.auth(), "If-Match", "\"1\"")).status()).isEqualTo(403);
        assertThat(ids(check(api.get("/returns", member.auth()), 200))).containsExactly(returnId);
        assertThat(ids(check(api.get("/returns", Api.bearer(newMember().token())), 200))).isEmpty();
        assertThat(ids(check(api.get("/returns", support()), 200))).contains(returnId);
        assertThat(check(api.get("/returns/" + returnId, member.auth()), 200).text("/id")).isEqualTo(returnId);
        assertThat(check(api.get("/orders/" + orderId + "/returns", member.auth()), 200).json()).hasSize(1);

        Api.Res approved = check(api.post("/returns/" + returnId + "/approve", Map.of("note", "Approved"),
                Api.plus(support(), "If-Match", created.etag())), 200);
        assertThat(approved.text("/status")).isEqualTo("APPROVED");
        Api.Res pickup = check(api.post("/returns/" + returnId + "/shipment", Map.of("carrierCode", "HCARR",
                "pickupScheduledFor", Instant.now().plus(2, ChronoUnit.DAYS).toString()), support()), 201);
        assertThat(pickup.header("Location")).isNotBlank();
        assertThat(check(api.get("/returns/" + returnId + "/shipment", storeAdmin()), 200).text("/status")).isNotBlank();
        check(api.post("/returns/" + returnId + "/shipment/receive", null, Api.plus(storeAdmin(), "If-Match", pickup.etag())), 200);

        String paymentId = check(api.get("/orders/" + orderId + "/payments", support()), 200).text("/0/id");
        Map<String, Object> refundBody = Map.of("amount", money("500.00"), "reason", "RETURN", "returnRequestId", returnId,
                "destination", "ORIGINAL_METHOD", "note", "Damaged book");
        String key = UUID.randomUUID().toString();
        Map<String, String> refundHeaders = Api.plus(support(), "Idempotency-Key", key);
        assertThat(api.post("/payments/" + paymentId + "/refunds", refundBody, support()).status()).isEqualTo(428);
        Api.Res refund = check(api.post("/payments/" + paymentId + "/refunds", refundBody, refundHeaders), 201);
        Api.Res replay = api.post("/payments/" + paymentId + "/refunds", refundBody, refundHeaders);
        assertThat(replay.status()).isIn(200, 201);
        assertThat(replay.text("/id")).isEqualTo(refund.text("/id"));
        assertThat(check(api.get("/refunds/" + refund.text("/id"), member.auth()), 200).text("/id")).isEqualTo(refund.text("/id"));
        assertThat(api.get("/refunds/" + refund.text("/id"), Api.bearer(newMember().token())).status()).isEqualTo(404);
        assertThat(check(api.get("/payments/" + paymentId + "/refunds", support()), 200).json()).hasSize(1);
        assertThat(check(api.get("/payments/" + paymentId + "/refunds", member.auth()), 200).json()).hasSize(1);
        assertThat(api.get("/payments/" + paymentId + "/refunds", Api.bearer(newMember().token())).status()).isEqualTo(404);
    }

    // ---- wallet and digital goods ------------------------------------------------------------------------------

    @Test
    void walletAdjustments() {
        Member member = newMember();
        Map<String, Object> credit = Map.of("memberId", member.id().toString(), "type", "CREDIT",
                "amount", money("100.00"), "reason", "Goodwill");
        assertThat(api.post("/wallet/adjustments", credit, Api.plus(member.auth(), "Idempotency-Key", UUID.randomUUID().toString()))
                .status()).isEqualTo(403);
        Api.Res adjusted = check(api.post("/wallet/adjustments", credit,
                Api.plus(support(), "Idempotency-Key", UUID.randomUUID().toString())), 201);
        assertThat(adjusted.text("/type")).isEqualTo("CREDIT");
        assertThat(check(api.get("/wallet", member.auth()), 200).text("/balance/amount")).isEqualTo("100.00");
        assertThat(ids(check(api.get("/wallet/transactions", member.auth()), 200))).contains(adjusted.text("/id"));
        assertThat(api.get("/wallet").status()).isEqualTo(401);
    }

    @Test
    void digitalEntitlementDownloadAndRevoke() {
        Listing ebook = publish("EBOOK", "99.00");
        Member member = newMember();
        Api.Res order = placeOrder(member, ebook.editionId(), 1, false);
        pay(member, order.uuid("/id"), "CARD");

        Api.Res list = check(api.get("/digital-entitlements", member.auth()), 200);
        assertThat(list.json().get("content")).hasSize(1);
        String id = list.text("/content/0/id");
        assertThat(list.text("/content/0/status")).isEqualTo("ACTIVE");
        Api.Res link = check(api.post("/digital-entitlements/" + id + "/downloads", null, member.auth()), 201);
        assertThat(link.text("/url")).isNotBlank();

        assertThat(api.post("/digital-entitlements/" + id + "/revoke", Map.of("reason", "Fraud"), Api.plus(member.auth(), "If-Match", "\"1\"")).status())
                .isEqualTo(403);
        Api.Res revoked = check(api.post("/digital-entitlements/" + id + "/revoke", Map.of("reason", "Fraud"), Api.plus(support(), "If-Match", list.text("/content/0/version") == null ? "\"1\"" : "\"" + list.text("/content/0/version") + "\"")), 200);
        assertThat(revoked.text("/status")).isEqualTo("REVOKED");
        Api.Res denied = api.post("/digital-entitlements/" + id + "/downloads", null, member.auth());
        assertThat(denied.status()).isEqualTo(409);
        assertThat(denied.text("/code")).isEqualTo("ENTITLEMENT_NOT_ACTIVE");
    }

    @Test
    void staffOperationsRejectMembers() {
        Member member = newMember();
        UUID any = UUID.randomUUID();
        assertThat(api.post("/carriers", Map.of("code", "X" + unique().toUpperCase(), "name", "x", "status", "ACTIVE"), member.auth()).status())
                .isEqualTo(403);
        assertThat(api.get("/rate-cards", member.auth()).status()).isEqualTo(403);
        assertThat(api.get("/shipping-zones", member.auth()).status()).isEqualTo(403);
        assertThat(api.post("/shipments/" + any + "/ready", null, Api.plus(member.auth(), "If-Match", "\"1\"")).status()).isEqualTo(403);
        assertThat(api.post("/returns/" + any + "/shipment/receive", null, Api.plus(member.auth(), "If-Match", "\"1\"")).status()).isEqualTo(403);
        assertThat(api.get("/orders/" + any, member.auth()).status()).isEqualTo(404);
    }
}
