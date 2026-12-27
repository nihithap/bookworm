package com.bookworm.api.model;

import jakarta.validation.Valid;

import java.util.List;
import java.util.UUID;

public record SuggestionResponse(
        List<@Valid Book> books,
        List<@Valid Author> authors,
        List<@Valid Category> categories,
        List<@Valid Publisher> publishers
) {
    public SuggestionResponse {
        books = books == null ? java.util.Collections.emptyList() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(books));
        authors = authors == null ? java.util.Collections.emptyList() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(authors));
        categories = categories == null ? java.util.Collections.emptyList() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(categories));
        publishers = publishers == null ? java.util.Collections.emptyList() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(publishers));
    }

    /**
     * @param coverImageUrl May be {@code null}.
     */
    public record Book(
            UUID id,
            String title,
            String coverImageUrl
    ) {
    }

    public record Author(
            UUID id,
            String displayName
    ) {
    }

    public record Category(
            UUID id,
            String name
    ) {
    }

    public record Publisher(
            UUID id,
            String name
    ) {
    }
}
