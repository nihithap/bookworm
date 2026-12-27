package com.bookworm.catalog.domain.service;

import java.text.Normalizer;
import java.util.Locale;
import java.util.function.Predicate;

/** URL slugs: lower case ASCII letters and digits separated by single hyphens. */
public final class Slugs {

    private Slugs() {
    }

    public static String of(String text) {
        String s = Normalizer.normalize(text == null ? "" : text, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("(^-+|-+$)", "");
        return s.isEmpty() ? "item" : s.substring(0, Math.min(s.length(), 200));
    }

    /** The base slug, or {@code base-2}, {@code base-3}, ... for the first one that is free. */
    public static String unique(String base, Predicate<String> taken) {
        String candidate = base;
        for (int i = 2; taken.test(candidate); i++) {
            candidate = base + "-" + i;
        }
        return candidate;
    }
}
