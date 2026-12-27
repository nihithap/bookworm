package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import java.util.List;

public record OrderTimelineResponse(
        @NotNull List<@Valid OrderTimelineEvent> events
) {
    public OrderTimelineResponse {
        events = events == null ? java.util.Collections.emptyList() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(events));
    }
}
