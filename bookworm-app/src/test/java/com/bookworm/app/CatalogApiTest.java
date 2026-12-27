package com.bookworm.app;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Catalogue administration and the public browse and search endpoints. */
class CatalogApiTest extends ShopSupport {

    private List<String> ids(Api.Res page) {
        List<String> out = new java.util.ArrayList<>();
        page.json().get("content").forEach(n -> out.add(n.get("id").asText()));
        return out;
    }

    @Test
    void publisherAuthorAndCategoryCrud() {
        String u = unique();
        Api.Res publisher = check(api.post("/publishers", Map.of("name", "Pub " + u), manager()), 201);
        assertThat(api.post("/publishers", Map.of("name", "Pub " + u), manager()).text("/code"))
                .isEqualTo("PUBLISHER_NAME_ALREADY_EXISTS");
        Api.Res renamed = check(api.put("/publishers/" + publisher.text("/id"), Map.of("name", "Pub2 " + u),
                Api.plus(manager(), "If-Match", publisher.etag())), 200);
        assertThat(renamed.text("/name")).isEqualTo("Pub2 " + u);
        assertThat(renamed.text("/slug")).isEqualTo("pub2-" + u);
        assertThat(ids(check(api.get("/publishers?q=Pub2 " + u), 200))).containsExactly(publisher.text("/id"));
        check(api.delete("/publishers/" + publisher.text("/id"), Api.plus(manager(), "If-Match", renamed.etag())), 204);

        Api.Res author = check(api.post("/authors", Map.of("displayName", "Writer " + u, "biography", "Writes."), manager()), 201);
        assertThat(author.text("/slug")).isEqualTo("writer-" + u);
        Api.Res moved = check(api.put("/authors/" + author.text("/id"), Map.of("displayName", "Writer " + u, "slug", "w-" + u),
                Api.plus(manager(), "If-Match", author.etag())), 200);
        assertThat(moved.text("/slug")).isEqualTo("w-" + u);
        assertThat(api.post("/authors", Map.of("displayName", "Other " + u, "slug", "w-" + u), manager()).text("/code"))
                .isEqualTo("AUTHOR_SLUG_ALREADY_EXISTS");
        assertThat(check(api.get("/authors?sort=displayName,desc&q=Writer " + u), 200).json().get("totalElements").asInt())
                .isEqualTo(1);

        Api.Res root = check(api.post("/categories", Map.of("name", "Root " + u), manager()), 201);
        Api.Res child = check(api.post("/categories", Map.of("name", "Child " + u, "parentId", root.text("/id")), manager()), 201);
        Api.Res updated = check(api.put("/categories/" + child.text("/id"),
                Map.of("name", "Child2 " + u, "parentId", root.text("/id"), "sortOrder", 3),
                Api.plus(manager(), "If-Match", child.etag())), 200);
        assertThat(updated.text("/slug")).isEqualTo("child2-" + u);
        JsonNode flat = check(api.get("/categories?view=FLAT&includeCounts=true"), 200).json();
        assertThat(flat.findValuesAsText("id")).contains(root.text("/id"), child.text("/id"));
        assertThat(check(api.get("/categories?parentId=" + root.text("/id")), 200).json().findValuesAsText("id"))
                .contains(child.text("/id"));
        assertThat(api.delete("/categories/" + root.text("/id"), Api.plus(manager(), "If-Match", root.etag())).text("/code"))
                .isIn("CATEGORY_NOT_EMPTY", "VERSION_CONFLICT");
        Api.Res detached = check(api.post("/categories/" + child.text("/id") + "/move", Map.of("sortOrder", 1),
                Api.plus(manager(), "If-Match", updated.etag())), 200);
        assertThat(detached.json().path("parentId").isNull() || detached.json().path("parent").isNull()).isTrue();
        check(api.delete("/categories/" + child.text("/id"), Api.plus(manager(), "If-Match", detached.etag())), 204);
    }

    @Test
    void bookLifecycleAndVisibility() {
        Listing l = publish("PAPERBACK", "399.00");
        String bookPath = "/books/" + l.bookId();

        Api.Res book = check(api.get(bookPath), 200);
        assertThat(book.text("/status")).isEqualTo("PUBLISHED");
        assertThat(book.json().get("editions")).hasSize(1);
        assertThat(book.text("/defaultEdition/price/amount")).isEqualTo("399.00");

        // update without a slug keeps the book valid and gets a slug from the title
        Map<String, Object> body = Map.of("title", l.title() + " II", "publisherId", l.publisherId().toString(),
                "authorIds", List.of(l.authorId().toString()), "categoryIds", List.of(l.categoryId().toString()),
                "primaryCategoryId", l.categoryId().toString(), "coverImageUrl", "https://img.example.com/new.jpg");
        Api.Res updated = check(api.put(bookPath, body, Api.plus(manager(), "If-Match", etagOf(l.bookId()))), 200);
        assertThat(updated.text("/slug")).isEqualTo(updated.text("/title").toLowerCase().replace(' ', '-'));

        // filters
        String authorFilter = "/books?authorId=" + l.authorId();
        assertThat(ids(check(api.get(authorFilter), 200))).containsExactly(l.bookId().toString());
        assertThat(ids(check(api.get("/books?categoryId=" + l.categoryId() + "&format=PAPERBACK&language=en&minPrice=100&maxPrice=500"
                + "&availability=IN_STOCK&sort=price,asc"), 200))).containsExactly(l.bookId().toString());
        assertThat(ids(check(api.get("/books?categoryId=" + l.categoryId() + "&minPrice=500"), 200))).isEmpty();
        assertThat(ids(check(api.get("/authors/" + l.authorId() + "/books"), 200))).containsExactly(l.bookId().toString());
        assertThat(ids(check(api.get("/publishers/" + l.publisherId() + "/books?sort=title,asc"), 200)))
                .containsExactly(l.bookId().toString());

        // search
        String token = l.title().substring("Zebra ".length());
        Api.Res found = check(api.get("/search/books?q=" + token + "&includeFacets=true&sort=relevance"), 200);
        assertThat(ids(found)).contains(l.bookId().toString());
        assertThat(found.json().get("facets").isNull()).isFalse();
        assertThat(check(api.get("/search/suggestions?q=Zeb&limit=5"), 200).json().isObject()).isTrue();
        assertThat(check(api.get("/search/filters?categoryId=" + l.categoryId()), 200).json().isObject()).isTrue();
        assertThat(check(api.get("/reference/languages"), 200).json().findValuesAsText("code")).contains("en");
        assertThat(check(api.get("/reference/book-formats"), 200).json().findValuesAsText("code")).contains("EBOOK");
        assertThat(check(api.get("/reference/currencies"), 200).json().findValuesAsText("code")).contains("INR");

        // editions and prices
        Api.Res editions = check(api.get(bookPath + "/editions"), 200);
        assertThat(editions.json()).hasSize(1);
        Api.Res second = check(api.post(bookPath + "/editions", Map.of("formatCode", "HARDCOVER", "languageCode", "en",
                "isbn13", isbn13(), "weightGrams", 700, "initialPrice", money("699.00")), manager()), 201);
        assertThat(second.header("Location")).isEqualTo("/api/v1" + bookPath + "/editions/" + second.text("/id"));
        String editionPath = bookPath + "/editions/" + second.text("/id");
        Api.Res changed = check(api.put(editionPath, Map.of("languageCode", "en", "pageCount", 320, "weightGrams", 650),
                Api.plus(manager(), "If-Match", second.etag())), 200);
        Api.Res soldOut = check(api.put(editionPath + "/availability", Map.of("availabilityStatus", "OUT_OF_STOCK"),
                Api.plus(manager(), "If-Match", changed.etag())), 200);
        assertThat(soldOut.text("/availabilityStatus")).isEqualTo("OUT_OF_STOCK");
        check(api.post(editionPath + "/prices", Map.of("price", money("649.00"), "effectiveFrom", "2030-01-01T00:00:00Z"),
                manager()), 201);
        Api.Res prices = check(api.get(editionPath + "/prices?currency=INR", manager()), 200);
        assertThat(prices.json().size()).isGreaterThanOrEqualTo(2);
        assertThat(check(api.get(editionPath + "/prices?currency=USD", manager()), 200).json()).isEmpty();
        assertThat(api.get(editionPath + "/prices", Api.bearer(staff())).status()).isEqualTo(403);
        check(api.delete(editionPath, Api.plus(manager(), "If-Match", soldOut.etag())), 204);

        // only a catalogue manager sees books that are not published
        Api.Res unpublished = check(api.post(bookPath + "/unpublish", null, Api.plus(manager(), "If-Match", etagOf(l.bookId()))), 200);
        assertThat(unpublished.text("/status")).isEqualTo("UNPUBLISHED");
        assertThat(api.get(bookPath).status()).isEqualTo(404);
        assertThat(check(api.get(bookPath, manager()), 200).text("/status")).isEqualTo("UNPUBLISHED");
        assertThat(ids(check(api.get(authorFilter), 200))).isEmpty();
        assertThat(ids(check(api.get(authorFilter + "&status=UNPUBLISHED", manager()), 200))).containsExactly(l.bookId().toString());
        check(api.post(bookPath + "/publish", null, Api.plus(manager(), "If-Match", unpublished.etag())), 200);
        Api.Res discontinued = check(api.post(bookPath + "/discontinue", null, Api.plus(manager(), "If-Match", etagOf(l.bookId()))), 200);
        assertThat(discontinued.text("/status")).isEqualTo("DISCONTINUED");
    }

    @Test
    void membersFollowAuthors() {
        Listing l = publish("PAPERBACK", "199.00");
        Member member = newMember();
        String follow = "/authors/" + l.authorId() + "/follow";
        assertThat(api.put(follow, null, Map.of()).status()).isEqualTo(401);
        check(api.put(follow, null, member.auth()), 204);
        check(api.put(follow, null, member.auth()), 204);
        Api.Res mine = check(api.get("/users/me/followed-authors", member.auth()), 200);
        assertThat(mine.json().get("content").toString()).contains(l.authorId().toString());
        Api.Res author = check(api.get("/authors/" + l.authorId(), member.auth()), 200);
        assertThat(author.json().get("followedByMe").asBoolean()).isTrue();
        assertThat(author.json().get("followerCount").asInt()).isEqualTo(1);
        check(api.delete(follow, member.auth()), 204);
        assertThat(check(api.get("/users/me/followed-authors", member.auth()), 200).json().get("totalElements").asInt()).isZero();
        assertThat(api.put("/authors/" + UUID.randomUUID() + "/follow", null, member.auth()).status()).isEqualTo(404);
    }

    private String etagOf(UUID bookId) {
        return check(api.get("/books/" + bookId, manager()), 200).etag();
    }
}
