package com.bookworm.api.model;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

/**
 * @param carrierCode Must be an ACTIVE carrier.
 * @param pickupScheduledFor In the future and at most 14 days ahead.
 * @param pickupAddressId Defaults to the order's shipping address snapshot.
 */
public record ScheduleReturnPickupRequest(
        @Size(min = 2, max = 30) @Pattern(regexp = "^[A-Z0-9_]+$") String carrierCode,
        @NotNull Instant pickupScheduledFor,
        UUID pickupAddressId
) {
}
