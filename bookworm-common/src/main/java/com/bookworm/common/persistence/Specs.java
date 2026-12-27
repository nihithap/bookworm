package com.bookworm.common.persistence;

import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.From;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import org.hibernate.query.criteria.HibernateCriteriaBuilder;
import org.springframework.data.jpa.domain.Specification;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Null-safe building blocks for {@link Specification}s.
 *
 * <p>Every factory returns a specification that adds <em>no restriction</em> when its value is
 * {@code null}, blank or empty. That lets a search combine optional filters without {@code if} chains:
 *
 * <pre>{@code
 * Specs.<Review>eq("status", criteria.status())
 *      .and(Specs.ge("rating", criteria.minRating()))
 *      .and(Specs.containsIgnoreCase("title", criteria.text()));
 * }</pre>
 *
 * <p>Attribute names may be dotted ({@code "member.id"}); association ids are read without a join.
 */
public final class Specs {

    private static final char ESCAPE = '\\';

    private Specs() {
    }

    /** No restriction. */
    public static <T> Specification<T> all() {
        return (root, query, cb) -> cb.conjunction();
    }

    public static <T> Specification<T> eq(String attribute, Object value) {
        if (value == null) {
            return all();
        }
        return (root, query, cb) -> cb.equal(path(root, attribute), value);
    }

    public static <T> Specification<T> in(String attribute, Collection<?> values) {
        if (values == null || values.isEmpty()) {
            return all();
        }
        return (root, query, cb) -> path(root, attribute).in(values);
    }

    /** {@code attribute >= value}. */
    public static <T, V extends Comparable<? super V>> Specification<T> ge(String attribute, V value) {
        if (value == null) {
            return all();
        }
        return (root, query, cb) -> cb.greaterThanOrEqualTo(Specs.<V>path(root, attribute), value);
    }

    /** {@code attribute <= value}. */
    public static <T, V extends Comparable<? super V>> Specification<T> le(String attribute, V value) {
        if (value == null) {
            return all();
        }
        return (root, query, cb) -> cb.lessThanOrEqualTo(Specs.<V>path(root, attribute), value);
    }

    /** {@code attribute >= from} and {@code attribute < to}; either bound may be {@code null}. */
    public static <T, V extends Comparable<? super V>> Specification<T> inRange(String attribute, V from, V toExclusive) {
        Specification<T> spec = all();
        if (from != null) {
            spec = spec.and(ge(attribute, from));
        }
        if (toExclusive != null) {
            spec = spec.and((root, query, cb) -> cb.lessThan(Specs.<V>path(root, attribute), toExclusive));
        }
        return spec;
    }

    /**
     * Case-insensitive "contains" using {@code ILIKE}, so PostgreSQL trigram (GIN) indexes can be used.
     * {@code %}, {@code _} and {@code \} in the user's text are escaped.
     */
    public static <T> Specification<T> containsIgnoreCase(String attribute, String text) {
        if (text == null || text.isBlank()) {
            return all();
        }
        return (root, query, cb) -> ilike(cb, Specs.<String>path(root, attribute), text);
    }

    /** OR of {@link #containsIgnoreCase} over several attributes. */
    public static <T> Specification<T> anyContainsIgnoreCase(String text, String... attributes) {
        if (text == null || text.isBlank() || attributes.length == 0) {
            return all();
        }
        return (root, query, cb) -> {
            List<Predicate> any = new ArrayList<>();
            for (String attribute : attributes) {
                any.add(ilike(cb, Specs.<String>path(root, attribute), text));
            }
            return cb.or(any.toArray(Predicate[]::new));
        };
    }

    /** {@code ILIKE '%text%'} on an arbitrary string expression (for example one built in a subquery). */
    public static Predicate ilike(jakarta.persistence.criteria.CriteriaBuilder cb, Expression<String> expression, String text) {
        String pattern = "%" + escapeLike(text.trim()) + "%";
        if (cb instanceof HibernateCriteriaBuilder hcb) {
            return hcb.ilike(expression, pattern, ESCAPE);
        }
        return cb.like(cb.lower(expression), pattern.toLowerCase(), ESCAPE);
    }

    public static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    /** Resolves a dotted attribute path such as {@code "edition.book.id"}. */
    @SuppressWarnings("unchecked")
    public static <V> Path<V> path(From<?, ?> from, String attribute) {
        Path<?> current = from;
        for (String part : attribute.split("\\.")) {
            current = current.get(part);
        }
        return (Path<V>) current;
    }
}
