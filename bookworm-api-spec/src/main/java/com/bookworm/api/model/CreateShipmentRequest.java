package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * @param shippingMethodCode Must be an ACTIVE method. Defaults to the method on the order.
 * @param items Lines must belong to the order and be physical. No duplicate `orderLineId`.
 */
public record CreateShipmentRequest(
        @Pattern(regexp = "^[A-Z0-9_]{2,30}$") String shippingMethodCode,
        @NotNull @Size(min = 1, max = 50) List<@NotNull @Valid CreateShipmentItem> items
) {
    public CreateShipmentRequest {
        items = items == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(items));
    }
}
