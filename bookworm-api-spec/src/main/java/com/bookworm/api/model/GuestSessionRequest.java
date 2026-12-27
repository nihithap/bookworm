package com.bookworm.api.model;

import jakarta.validation.constraints.Size;

public record GuestSessionRequest(
        @Size(max = 255) String userAgent
) {
}
