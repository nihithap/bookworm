package com.bookworm.api.model;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * @param gatewayOrderRef Must match the payment attempt.
 * @param signature Verified against the gateway secret.
 */
public record ConfirmPaymentRequest(
        @NotNull @Size(min = 1, max = 100) String gatewayOrderRef,
        @NotNull @Size(min = 1, max = 100) String gatewayPaymentRef,
        @NotNull @Size(min = 1, max = 512) String signature
) {
}
