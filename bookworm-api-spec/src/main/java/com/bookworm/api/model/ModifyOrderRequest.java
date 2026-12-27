package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

/**
 * At least one of `shippingAddressId` or `lines` is required. Properties not sent are unchanged.
 * @param shippingAddressId Member's own serviceable address. Allowed until the first shipment is handed over.
 * @param lines Allowed only while no payment is captured. No duplicate `orderLineId`. Digital lines must stay
 *       at quantity 1.
 */
public record ModifyOrderRequest(
        UUID shippingAddressId,
        @Size(min = 1, max = 50) List<@NotNull @Valid ModifyOrderLine> lines
) {
    public ModifyOrderRequest {
        lines = lines == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(lines));
    }
}
