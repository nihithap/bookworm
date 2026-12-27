package com.bookworm.api.model;

import jakarta.validation.constraints.NotNull;

public record AvailabilityRequest(
        @NotNull AvailabilityStatus availabilityStatus
) {
}
