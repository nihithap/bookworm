package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Row of the My Orders list.
 * @param total Monetary amount.
 */
public record OrderSummaryResponse(
        @NotNull UUID id,
        @NotNull String orderNumber,
        @NotNull OrderStatus status,
        @NotNull Instant placedAt,
        @NotNull @Valid Money total,
        @NotNull @Min(1) Integer lineCount,
        @NotNull @Size(max = 3) List<@Valid FirstItem> firstItems,
        @NotNull Boolean hasDigitalItems,
        @NotNull Integer version
) {
    public OrderSummaryResponse {
        firstItems = firstItems == null ? java.util.Collections.emptyList() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(firstItems));
    }

    /**
     * @param coverImageUrl May be {@code null}.
     */
    public record FirstItem(
            @NotNull String title,
            String coverImageUrl
    ) {
    }
}
