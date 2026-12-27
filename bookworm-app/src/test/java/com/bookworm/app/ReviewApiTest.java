package com.bookworm.app;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Review submission, moderation queue, decisions and visibility. */
class ReviewApiTest extends ShopSupport {

    private static final String TEXT = "A thoughtful and well paced read that I would recommend.";

    private static List<String> ids(Api.Res page) {
        List<String> out = new ArrayList<>();
        page.json().get("content").forEach(n -> out.add(n.get("id").asText()));
        return out;
    }

    private Map<String, String> moderator() {
        return Api.bearer(staff("MODERATOR"));
    }

    private Map<String, Object> review(int rating, String title) {
        return Map.of("rating", rating, "title", title, "body", TEXT);
    }

    @Test
    void reviewIsHiddenUntilApprovedThenCountsInTheRating() {
        Listing book = publish("PAPERBACK", "220.00");
        String reviews = "/books/" + book.bookId() + "/reviews";
        Member reader = newMember();

        assertThat(api.post(reviews, review(5, "Great"), Map.of()).status()).isEqualTo(401);
        assertThat(api.post(reviews, review(6, "Great"), reader.auth()).status()).isEqualTo(400);
        Api.Res created = check(api.post(reviews, review(5, "Great"), reader.auth()), 201);
        assertThat(created.text("/status")).isEqualTo("PENDING_MODERATION");
        assertThat(created.header("Location")).isEqualTo("/api/v1/reviews/" + created.text("/id"));
        String id = created.text("/id");
        assertThat(api.post(reviews, review(4, "Again"), reader.auth()).status()).isEqualTo(409);

        assertThat(ids(check(api.get(reviews), 200))).doesNotContain(id);
        assertThat(check(api.get("/books/" + book.bookId() + "/rating-summary"), 200).number("/count")).isZero();
        assertThat(api.get("/reviews/" + id).status()).isEqualTo(404);
        assertThat(check(api.get("/reviews/" + id, reader.auth()), 200).text("/status")).isEqualTo("PENDING_MODERATION");
        assertThat(api.get("/reviews/" + id, Api.bearer(newMember().token())).status()).isEqualTo(404);
        assertThat(ids(check(api.get("/users/me/reviews", reader.auth()), 200))).containsExactly(id);

        assertThat(api.get("/moderation/reviews", reader.auth()).status()).isEqualTo(403);
        assertThat(ids(check(api.get("/moderation/reviews?status=PENDING_MODERATION&bookId=" + book.bookId(), moderator()), 200)))
                .containsExactly(id);
        assertThat(api.post("/reviews/" + id + "/approve", Map.of("note", "ok"),
                Api.plus(reader.auth(), "If-Match", created.etag())).status()).isEqualTo(403);
        Api.Res approved = check(api.post("/reviews/" + id + "/approve", Map.of("note", "Looks fine"),
                Api.plus(moderator(), "If-Match", created.etag())), 200);
        assertThat(approved.text("/status")).isEqualTo("PUBLISHED");

        assertThat(ids(check(api.get(reviews), 200))).containsExactly(id);
        assertThat(ids(check(api.get(reviews + "?rating=5&sort=createdAt,desc"), 200))).containsExactly(id);
        assertThat(ids(check(api.get(reviews + "?rating=1"), 200))).isEmpty();
        assertThat(check(api.get("/reviews/" + id), 200).text("/title")).isEqualTo("Great");
        Api.Res summary = check(api.get("/books/" + book.bookId() + "/rating-summary"), 200);
        assertThat(summary.number("/count")).isEqualTo(1);
        assertThat(summary.text("/average")).startsWith("5");
        assertThat(check(api.get(reviews, reader.auth()), 200).text("/myReview/id")).isEqualTo(id);

        List<String> decisions = check(api.get("/reviews/" + id + "/moderation-history", moderator()), 200)
                .json().findValuesAsText("decision");
        assertThat(decisions).isNotEmpty();
        assertThat(api.get("/reviews/" + id + "/moderation-history", reader.auth()).status()).isEqualTo(403);
    }

    @Test
    void ownerEditGoesBackToModerationAndOwnerCanDelete() {
        Listing book = publish("PAPERBACK", "230.00");
        String reviews = "/books/" + book.bookId() + "/reviews";
        Member reader = newMember();
        Api.Res created = check(api.post(reviews, review(4, "Good"), reader.auth()), 201);
        String id = created.text("/id");
        Api.Res approved = check(api.post("/reviews/" + id + "/approve", Map.of("note", "ok"),
                Api.plus(moderator(), "If-Match", created.etag())), 200);

        assertThat(api.put("/reviews/" + id, review(3, "Edited"), reader.auth()).status()).isEqualTo(428);
        assertThat(api.put("/reviews/" + id, review(3, "Edited"),
                Api.plus(Api.bearer(newMember().token()), "If-Match", approved.etag())).status()).isEqualTo(404);
        Api.Res edited = check(api.put("/reviews/" + id, review(3, "Edited"),
                Api.plus(reader.auth(), "If-Match", approved.etag())), 200);
        assertThat(edited.text("/status")).isEqualTo("PENDING_MODERATION");
        assertThat(ids(check(api.get(reviews), 200))).doesNotContain(id);
        assertThat(api.put("/reviews/" + id, review(3, "Stale"),
                Api.plus(reader.auth(), "If-Match", approved.etag())).status()).isEqualTo(409);

        check(api.delete("/reviews/" + id, Api.plus(reader.auth(), "If-Match", edited.etag())), 204);
        assertThat(ids(check(api.get("/users/me/reviews", reader.auth()), 200))).doesNotContain(id);
    }

    @Test
    void moderatorRejectsAndRemoves() {
        Listing book = publish("PAPERBACK", "240.00");
        String reviews = "/books/" + book.bookId() + "/reviews";
        Member first = newMember();
        Member second = newMember();
        Api.Res a = check(api.post(reviews, review(1, "Bad"), first.auth()), 201);
        Api.Res b = check(api.post(reviews, review(2, "Poor"), second.auth()), 201);

        assertThat(api.post("/reviews/" + a.text("/id") + "/reject", Map.of(), Api.plus(moderator(), "If-Match", a.etag()))
                .status()).isEqualTo(400);
        Api.Res rejected = check(api.post("/reviews/" + a.text("/id") + "/reject", Map.of("reason", "Contains spam"),
                Api.plus(moderator(), "If-Match", a.etag())), 200);
        assertThat(rejected.text("/status")).isEqualTo("REJECTED");
        assertThat(rejected.text("/rejectionReason")).isEqualTo("Contains spam");
        assertThat(check(api.get("/users/me/reviews?status=REJECTED", first.auth()), 200).json().get("content")).hasSize(1);

        Api.Res approved = check(api.post("/reviews/" + b.text("/id") + "/approve", Map.of("note", "ok"),
                Api.plus(moderator(), "If-Match", b.etag())), 200);
        Api.Res removed = check(api.post("/reviews/" + b.text("/id") + "/remove", Map.of("reason", "Policy violation"),
                Api.plus(moderator(), "If-Match", approved.etag())), 200);
        assertThat(removed.text("/status")).isIn("REMOVED", "REJECTED");
        assertThat(ids(check(api.get(reviews), 200))).isEmpty();
        assertThat(check(api.get("/books/" + book.bookId() + "/rating-summary"), 200).number("/count")).isZero();
        assertThat(check(api.get("/reviews/" + b.text("/id") + "/moderation-history", moderator()), 200).json().size())
                .isGreaterThanOrEqualTo(2);
    }
}
