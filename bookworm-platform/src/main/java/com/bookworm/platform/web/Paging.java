package com.bookworm.platform.web;

import com.bookworm.common.persistence.SortParser;
import java.util.Map;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/** Builds the {@link Pageable} of a list endpoint from {@code page}, {@code size} and {@code sort}. */
public final class Paging {

    private Paging() {
    }

    /** No sort: the service decides the order. */
    public static Pageable of(int page, int size) {
        return PageRequest.of(page, size);
    }

    /**
     * @param allowed  public sort field to entity attribute; the spec pattern has already rejected other fields
     * @param fallback order used when {@code sort} is absent
     */
    public static Pageable of(int page, int size, String sort, Map<String, String> allowed, Sort fallback) {
        return PageRequest.of(page, size, SortParser.parse(sort, allowed, fallback));
    }
}
