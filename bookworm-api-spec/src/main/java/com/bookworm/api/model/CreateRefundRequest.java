package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/**
 * @param amount At most the captured amount minus refunds already issued or in progress. Same currency as the
 *       payment.
 * @param returnRequestId Required when `reason=RETURN`. Must belong to the payment's order.
 */
public record CreateRefundRequest(
        @NotNull @Valid PositiveMoney amount,
        @NotNull Reason reason,
        UUID returnRequestId,
        Destination destination,
        @Size(max = 300) String note
) {
    public CreateRefundRequest {
        destination = destination == null ? Destination.ORIGINAL_METHOD : destination;
    }

    public enum Reason {
        ORDER_CANCELLED,
        RETURN,
        GATEWAY_ERROR,
        GOODWILL
    }

    public enum Destination {
        ORIGINAL_METHOD,
        WALLET
    }
}
