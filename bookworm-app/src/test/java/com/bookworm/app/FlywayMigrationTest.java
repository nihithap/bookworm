package com.bookworm.app;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The Flyway migrations V1..V6 against a database they built themselves: all applied, the seed data is complete and
 * consistent, and the API serves it. Needs a database created by Flyway, so it does not run against a schema loaded by
 * hand.
 */
class FlywayMigrationTest extends ShopSupport {

    private static final List<String> MENU_CATEGORIES = List.of("Romance", "Mystery", "Science Fiction", "Fantasy",
            "Historical", "Biography", "Self-help", "Memoir", "Travel", "Cooking", "Children's", "Young Adult",
            "Comics & Graphic Novels", "Poetry", "Drama", "Science", "Philosophy", "Religion", "Language Learning");

    /** slug, title, author, publisher, format, price, primary category, number of categories. */
    private record SeedBook(String slug, String title, String author, String publisher, String format, String price,
                            String primaryCategory, int categories) {
    }

    private static final List<SeedBook> BOOKS = List.of(
            new SeedBook("the-art-of-focus", "The Art of Focus", "Arjun Patel", "Lighthouse Press", "PAPERBACK", "399.00", "self-help", 2),
            new SeedBook("the-art-of-learning", "The Art of Learning", "Raj Patel", "Lighthouse Press", "PAPERBACK", "259.00", "self-help", 2),
            new SeedBook("the-path-to-success", "The Path to Success", "James Wright", "Lighthouse Press", "PAPERBACK", "359.00", "self-help", 2),
            new SeedBook("the-midnight-hour", "The Midnight Hour", "James Adams", "Northwind Books", "PAPERBACK", "299.00", "thriller", 3),
            new SeedBook("beneath-the-stars", "Beneath the Stars", "Jessica Martin", "Northwind Books", "HARDCOVER", "499.00", "love", 3),
            new SeedBook("the-final-frontier", "The Final Frontier", "Laura Mitchell", "Northwind Books", "PAPERBACK", "359.00", "thriller", 2),
            new SeedBook("joy-of-minimalism", "Joy of Minimalism", "Daniel Reed", "Lighthouse Press", "PAPERBACK", "149.00", "self-help", 2),
            new SeedBook("the-vanishing-house", "The Vanishing House", "Clara Nelson", "Paper Kite Publishing", "EBOOK", "99.00", "horror", 2),
            new SeedBook("the-lost-kitten", "The Lost Kitten", "Emily Parker", "Paper Kite Publishing", "HARDCOVER", "339.00", "childrens", 2));

    @Test
    void everyMigrationIsApplied() {
        List<Map<String, Object>> history = jdbc.queryForList(
                "select version, description, success from flyway_schema_history where version is not null order by installed_rank");
        assertThat(history).extracting(r -> r.get("version")).containsExactly("1", "2", "3", "4", "5", "6");
        assertThat(history).extracting(r -> r.get("description")).containsExactly("initial schema", "seed categories",
                "seed books", "seed authors", "seed publishers", "seed default store");
        assertThat(history).extracting(r -> r.get("success")).containsOnly(true);
    }

    @Test
    void referenceDataOfTheInitialSchemaIsPresent() {
        assertThat(jdbc.queryForList("select code from identity.role", String.class)).contains("CUSTOMER",
                "STORE_ADMIN", "CATALOG_MANAGER", "SUPPORT", "MODERATOR", "PLATFORM_ADMIN");
        assertThat(jdbc.queryForList("select code from ref.book_format", String.class)).contains("PAPERBACK",
                "HARDCOVER", "EBOOK");
        assertThat(jdbc.queryForList("select code from ref.currency", String.class)).contains("INR");
    }

    @Test
    void theMenuCategoriesOfTheStorefrontAreSeeded() {
        assertThat(jdbc.queryForList("select name from catalog.category where not is_deleted", String.class))
                .containsAll(MENU_CATEGORIES).contains("Fiction", "Non-fiction", "Thriller", "Horror", "Love");
    }

    @Test
    void everySeedBookIsCompleteAndConsistent() {
        for (SeedBook book : BOOKS) {
            Map<String, Object> row = jdbc.queryForMap("""
                    select b.title, b.status, a.display_name as author, p.name as publisher, f.code as format,
                           l.iso_code as language, pr.amount, c.code as currency, e.availability_status
                    from catalog.book b
                    join catalog.publisher p on p.id = b.publisher_id
                    join catalog.book_author ba on ba.book_id = b.id and ba.author_order = 1 and not ba.is_deleted
                    join catalog.author a on a.id = ba.author_id
                    join catalog.edition e on e.book_id = b.id and not e.is_deleted
                    join ref.book_format f on f.id = e.format_id
                    join ref.language l on l.id = e.language_id
                    join catalog.edition_price pr on pr.edition_id = e.id and pr.valid_to is null and not pr.is_deleted
                    join ref.currency c on c.id = pr.currency_id
                    where b.slug = ?""", book.slug());
            assertThat(row).as(book.slug()).containsEntry("title", book.title()).containsEntry("status", "PUBLISHED")
                    .containsEntry("author", book.author()).containsEntry("publisher", book.publisher())
                    .containsEntry("format", book.format()).containsEntry("language", "en")
                    .containsEntry("currency", "INR").containsEntry("availability_status", "IN_STOCK");
            assertThat((java.math.BigDecimal) row.get("amount")).as(book.slug()).isEqualByComparingTo(book.price());

            assertThat(jdbc.queryForObject("""
                    select count(*) from catalog.book_category bc join catalog.book b on b.id = bc.book_id
                    where b.slug = ? and not bc.is_deleted""", Integer.class, book.slug())).isEqualTo(book.categories());
            assertThat(jdbc.queryForList("""
                    select c.slug from catalog.book_category bc join catalog.book b on b.id = bc.book_id
                    join catalog.category c on c.id = bc.category_id
                    where b.slug = ? and bc.is_primary and not bc.is_deleted""", String.class, book.slug()))
                    .as(book.slug()).containsExactly(book.primaryCategory());
        }
    }

    @Test
    void physicalEditionsHaveAWeightAndTheEbookDoesNot() {
        assertThat(jdbc.queryForList("""
                select e.weight_grams is not null from catalog.edition e join ref.book_format f on f.id = e.format_id
                join catalog.book b on b.id = e.book_id
                where b.slug = any (?) and not f.is_digital""",
                Boolean.class, (Object) BOOKS.stream().map(SeedBook::slug).toArray(String[]::new))).hasSize(8)
                .containsOnly(true);
        assertThat(jdbc.queryForObject("""
                select e.weight_grams from catalog.edition e join catalog.book b on b.id = e.book_id
                where b.slug = 'the-vanishing-house'""", Integer.class)).isNull();
    }

    @Test
    void seedIsbnsHaveValidCheckDigits() {
        for (String isbn : jdbc.queryForList("""
                select e.isbn13 from catalog.edition e join catalog.book b on b.id = e.book_id
                where b.slug = any (?)""", String.class, (Object) BOOKS.stream().map(SeedBook::slug).toArray(String[]::new))) {
            int sum = 0;
            for (int i = 0; i < 13; i++) {
                sum += (isbn.charAt(i) - '0') * (i % 2 == 0 ? 1 : 3);
            }
            assertThat(sum % 10).as(isbn).isZero();
        }
    }

    @Test
    void bookPublisherIsMandatoryAgain() {
        assertThat(jdbc.queryForObject("""
                select is_nullable from information_schema.columns
                where table_schema = 'catalog' and table_name = 'book' and column_name = 'publisher_id'""", String.class))
                .isEqualTo("NO");
    }

    @Test
    void defaultStoreAndPolicyAreSeeded() {
        Map<String, Object> row = jdbc.queryForMap("""
                select s.status, c.code as currency, p.return_allowed, p.return_window_days
                from store.store s join ref.currency c on c.id = s.default_currency_id
                join store.store_policy p on p.store_id = s.id
                where s.code = 'BOOKWORM'""");
        assertThat(row).containsEntry("status", "ACTIVE").containsEntry("currency", "INR")
                .containsEntry("return_allowed", true).containsEntry("return_window_days", 30);
    }

    @Test
    void theApiServesTheSeededBooks() {
        for (SeedBook book : BOOKS) {
            String id = jdbc.queryForObject("select id::text from catalog.book where slug = ?", String.class, book.slug());
            Api.Res detail = check(api.get("/books/" + id), 200);
            assertThat(detail.text("/title")).isEqualTo(book.title());
            assertThat(detail.text("/defaultEdition/price/amount")).isEqualTo(book.price());
            assertThat(detail.text("/defaultEdition/price/currency")).isEqualTo("INR");
        }
        String authorId = jdbc.queryForObject("select id::text from catalog.author where slug = 'jessica-martin'", String.class);
        Api.Res byAuthor = check(api.get("/books?authorId=" + authorId), 200);
        assertThat(byAuthor.json().get("content")).hasSize(1);
        assertThat(byAuthor.text("/content/0/title")).isEqualTo("Beneath the Stars");
        assertThat(check(api.get("/search/books?q=Midnight"), 200).json().get("content").findValuesAsText("title"))
                .contains("The Midnight Hour");
    }
}
