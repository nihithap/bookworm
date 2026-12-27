package com.bookworm.common.persistence;

import java.util.Map;
import org.springframework.data.domain.Sort;

/** Turns the API {@code sort=field,dir} parameter into a {@link Sort}, accepting only whitelisted fields. */
public final class SortParser {

    private SortParser() {
    }

    /**
     * @param raw      for example {@code "displayName"} or {@code "name,desc"}; null or blank gives the default
     * @param allowed  API field name to entity attribute; unknown names fall back to the default
     * @param fallback used when {@code raw} is empty or not allowed
     */
    public static Sort parse(String raw, Map<String, String> allowed, Sort fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String[] parts = raw.split(",", 2);
        String attribute = allowed.get(parts[0].trim());
        if (attribute == null) {
            return fallback;
        }
        boolean desc = parts.length > 1 && "desc".equalsIgnoreCase(parts[1].trim());
        return Sort.by(desc ? Sort.Direction.DESC : Sort.Direction.ASC, attribute).and(Sort.by("id"));
    }
}
