package com.bookworm.api.model;

import jakarta.validation.Valid;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record Facets(
        List<@Valid Category> categories,
        List<@Valid Language> languages,
        List<@Valid Format> formats,
        List<@Valid PriceBucket> priceBuckets,
        List<@Valid Author> authors,
        List<@Valid Publisher> publishers
) {
    public Facets {
        categories = categories == null ? java.util.Collections.emptyList() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(categories));
        languages = languages == null ? java.util.Collections.emptyList() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(languages));
        formats = formats == null ? java.util.Collections.emptyList() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(formats));
        priceBuckets = priceBuckets == null ? java.util.Collections.emptyList() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(priceBuckets));
        authors = authors == null ? java.util.Collections.emptyList() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(authors));
        publishers = publishers == null ? java.util.Collections.emptyList() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(publishers));
    }

    public record Category(
            UUID id,
            String name,
            Integer count
    ) {
    }

    public record Language(
            String code,
            String name,
            Integer count
    ) {
    }

    public record Format(
            BookFormat code,
            Integer count
    ) {
    }

    public record PriceBucket(
            BigDecimal from,
            BigDecimal to,
            Integer count
    ) {
    }

    public record Author(
            UUID id,
            String displayName,
            Integer count
    ) {
    }

    public record Publisher(
            UUID id,
            String name,
            Integer count
    ) {
    }
}
