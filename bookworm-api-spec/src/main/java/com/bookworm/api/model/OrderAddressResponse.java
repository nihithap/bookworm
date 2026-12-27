package com.bookworm.api.model;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * Address snapshot stored with the order.
 * @param phone E.164 phone number.
 * @param line2 May be {@code null}.
 * @param pincode 6-digit postal code. Must exist in the postal-area reference data.
 */
public record OrderAddressResponse(
        @NotNull Type type,
        @NotNull String recipientName,
        @NotNull @Pattern(regexp = "^\\+[1-9][0-9]{7,14}$") String phone,
        @NotNull String line1,
        String line2,
        @NotNull String city,
        @NotNull String state,
        @NotNull @Pattern(regexp = "^[0-9]{6}$") String pincode,
        @NotNull String country
) {

    public enum Type {
        SHIPPING,
        BILLING
    }
}
