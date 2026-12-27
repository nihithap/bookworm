package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Initiates payment for an order. Send an `Idempotency-Key` header.
 * @param method `COD` only when the store policy allows it and the order holds physical items only.
 * @param walletAmount At most the wallet available balance and the amount due. Not allowed with
 *       `method=WALLET`. Same currency as the order.
 * @param returnUrl Required for `CARD`, `UPI` and `NET_BANKING`. Origin must be on the allow-list.
 */
public record InitiatePaymentRequest(
        @NotNull PaymentMethod method,
        @Valid PositiveMoney walletAmount,
        @Size(max = 500) @Pattern(regexp = "(?s)^https://.*") String returnUrl
) {
}
