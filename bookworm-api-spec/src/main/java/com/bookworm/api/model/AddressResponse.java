package com.bookworm.api.model;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.util.UUID;

/**
 * @param label May be {@code null}.
 * @param phone E.164 phone number.
 * @param line2 May be {@code null}.
 * @param pincode 6-digit postal code. Must exist in the postal-area reference data.
 */
public record AddressResponse(
        @NotNull UUID id,
        String label,
        @NotNull String recipientName,
        @NotNull @Pattern(regexp = "^\\+[1-9][0-9]{7,14}$") String phone,
        @NotNull String line1,
        String line2,
        @NotNull @Pattern(regexp = "^[0-9]{6}$") String pincode,
        String city,
        String state,
        String country,
        Boolean isDefault,
        Integer version
) {
}
