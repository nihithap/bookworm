package com.bookworm.api.model;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record RegisterResponse(
        @NotNull UUID memberId,
        @NotNull @Email String email,
        @NotNull Status status,
        @NotNull Boolean emailVerificationRequired
) {

    public enum Status {
        REGISTERED
    }
}
