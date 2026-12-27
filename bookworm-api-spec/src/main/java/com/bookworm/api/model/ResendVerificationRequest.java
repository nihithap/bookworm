package com.bookworm.api.model;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ResendVerificationRequest(
        @NotNull @Size(max = 254) @Email String email
) {
}
