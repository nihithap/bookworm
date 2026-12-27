package com.bookworm.api.model;

import jakarta.validation.Valid;

import java.util.List;

public record FilterOptionsResponse(
        List<@Valid LanguageResponse> languages,
        List<@Valid BookFormatResponse> formats,
        @Valid PriceRange priceRange,
        List<@Valid SortOption> sortOptions,
        List<@Valid CategoryRef> categories
) {
    public FilterOptionsResponse {
        languages = languages == null ? java.util.Collections.emptyList() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(languages));
        formats = formats == null ? java.util.Collections.emptyList() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(formats));
        sortOptions = sortOptions == null ? java.util.Collections.emptyList() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(sortOptions));
        categories = categories == null ? java.util.Collections.emptyList() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(categories));
    }

    /**
     * @param min Monetary amount.
     * @param max Monetary amount.
     */
    public record PriceRange(
            @Valid Money min,
            @Valid Money max
    ) {
    }

    public record SortOption(
            String code,
            String label
    ) {
    }
}
