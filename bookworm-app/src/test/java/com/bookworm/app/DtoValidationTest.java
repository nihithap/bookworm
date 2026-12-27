package com.bookworm.app;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.bookworm.api.model.AvailabilityStatus;
import com.bookworm.api.model.BookFormat;
import com.bookworm.api.model.BookRequest;
import com.bookworm.api.model.BookSummary;
import com.bookworm.api.model.CategoryRequest;
import com.bookworm.api.model.CreateReviewRequest;
import com.bookworm.api.model.EditionCreateRequest;
import com.bookworm.api.model.LoginRequest;
import com.bookworm.api.model.Money;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.exc.UnrecognizedPropertyException;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;

/** Bean Validation and null-safety rules of the generated request/response records. */
@IntegrationTest
class DtoValidationTest {

    @Autowired Validator validator;
    @Autowired ObjectMapper json;   // Spring Boot's mapper; the application sets spring.jackson.deserialization.fail-on-unknown-properties=true

    private static Set<String> paths(Set<? extends ConstraintViolation<?>> violations) {
        return violations.stream().map(v -> v.getPropertyPath().toString()).collect(Collectors.toSet());
    }

    @Test
    void requiredComponentIsReportedWhenNull() {
        assertEquals(Set.of("name"), paths(validator.validate(new CategoryRequest(null, null, null, null))));
        assertTrue(validator.validate(new CategoryRequest("Fiction", null, null, null)).isEmpty());
    }

    @Test
    void sizeAndPatternAreEnforced() {
        assertEquals(Set.of("slug"), paths(validator.validate(new CategoryRequest("Fiction", "Not A Slug", null, null))));
        assertEquals(Set.of("name"), paths(validator.validate(new CategoryRequest("x".repeat(101), null, null, null))));
        assertTrue(validator.validate(new CategoryRequest("Fiction", "sci-fi-2", null, null)).isEmpty());
    }

    @Test
    void unanchoredSchemaPatternMeansContains() {
        // schema pattern "\S" (no anchors) = "contains a non-blank character"
        assertEquals(Set.of("body"), paths(validator.validate(new CreateReviewRequest(5, null, " ".repeat(12)))));
        assertTrue(validator.validate(new CreateReviewRequest(5, null, "A fine read, would recommend.")).isEmpty());
    }

    @Test
    void numericBoundsAreEnforced() {
        assertEquals(Set.of("rating"), paths(validator.validate(new CreateReviewRequest(6, null, "A fine read, would recommend."))));
        assertEquals(Set.of("sortOrder"), paths(validator.validate(new CategoryRequest("Fiction", null, null, 10_000))));
    }

    @Test
    void nestedRecordIsValidated() {
        var bad = new EditionCreateRequest(BookFormat.PAPERBACK, "en", "9780306406157", null, null, null, null,
                new Money("12.5", "INR"));
        assertEquals(Set.of("initialPrice.amount"), paths(validator.validate(bad)));
        var good = new EditionCreateRequest(BookFormat.PAPERBACK, "en", "9780306406157", null, null, null, null,
                new Money("12.50", "INR"));
        assertTrue(validator.validate(good).isEmpty());
    }

    @Test
    void collectionElementsAndSizesAreValidated() {
        Set<UUID> withNull = new HashSet<>(); withNull.add(UUID.randomUUID()); withNull.add(null);
        var id = UUID.randomUUID();
        var bad = new BookRequest("T", null, null, null, id, withNull, Set.of(id), id, null);
        assertTrue(paths(validator.validate(bad)).stream().anyMatch(p -> p.startsWith("authorIds")));
        var empty = new BookRequest("T", null, null, null, id, Set.of(), Set.of(id), id, null);
        assertEquals(Set.of("authorIds"), paths(validator.validate(empty)));
        assertTrue(validator.validate(new BookRequest("T", null, null, null, id, Set.of(id), Set.of(id), id, null)).isEmpty());
    }

    @Test
    void absentRequestValuesGetSchemaDefaults() {
        assertEquals(0, new CategoryRequest("Fiction", null, null, null).sortOrder());
        var e = new EditionCreateRequest(BookFormat.EBOOK, "en", "9780306406157", null, null, LocalDate.of(2024, 1, 1), null,
                new Money("1.00", "INR"));
        assertEquals(AvailabilityStatus.IN_STOCK, e.availabilityStatus());
    }

    @Test
    void strictRequestRejectsUnknownJsonFields() {
        assertThrows(UnrecognizedPropertyException.class,
                () -> json.readValue("{\"name\":\"x\",\"bogus\":1}", CategoryRequest.class));
        assertDoesNotThrow(() -> json.readValue("{\"name\":\"x\"}", CategoryRequest.class));
    }

    @Test
    void responseCollectionsAreNeverNullAndImmutable() throws Exception {
        BookSummary s = json.readValue("{}", BookSummary.class);
        assertNotNull(s.authors());
        assertTrue(s.authors().isEmpty() && s.genres().isEmpty() && s.formats().isEmpty());
        assertThrows(UnsupportedOperationException.class, () -> s.authors().add(null));
    }

    @Test
    void requestCollectionsKeepNullAndAreCopied() throws Exception {
        assertNull(json.readValue("{}", BookRequest.class).authorIds());
        Set<UUID> source = new HashSet<>(Set.of(UUID.randomUUID()));
        var id = UUID.randomUUID();
        var r = new BookRequest("T", null, null, null, id, source, Set.of(id), id, null);
        source.clear();
        assertEquals(1, r.authorIds().size());
        assertThrows(UnsupportedOperationException.class, () -> r.authorIds().clear());
        assertEquals(Collections.emptySet(), new BookRequest("T", null, null, null, id, Set.of(), Set.of(id), id, null).authorIds());
    }

    @Test
    void secretsAreMaskedInToStringAndNeverSerialised() throws Exception {
        var login = new LoginRequest("a@b.co", "s3cret!", null);
        assertFalse(login.toString().contains("s3cret!"));
        assertTrue(login.toString().contains("***"));
        assertFalse(json.writeValueAsString(login).contains("s3cret!"));
        assertEquals("s3cret!", json.readValue("{\"email\":\"a@b.co\",\"password\":\"s3cret!\"}", LoginRequest.class).password());
    }
}
