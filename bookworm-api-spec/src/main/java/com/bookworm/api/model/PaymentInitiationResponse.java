package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import java.util.List;
import java.util.UUID;

/**
 * @param amountDue Monetary amount.
 */
public record PaymentInitiationResponse(
        @NotNull UUID orderId,
        @NotNull @Valid Money amountDue,
        @NotNull List<@Valid PaymentResponse> payments
) {
    public PaymentInitiationResponse {
        payments = payments == null ? java.util.Collections.emptyList() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(payments));
    }
}
