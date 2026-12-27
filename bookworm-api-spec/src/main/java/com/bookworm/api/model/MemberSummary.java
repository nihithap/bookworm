package com.bookworm.api.model;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotNull;

import java.util.List;
import java.util.UUID;

/**
 * @param lastName May be {@code null}.
 */
public record MemberSummary(
        @NotNull UUID id,
        @NotNull String firstName,
        String lastName,
        @NotNull @Email String email,
        List<String> roles,
        List<String> entitlements
) {
    public MemberSummary {
        roles = roles == null ? java.util.Collections.emptyList() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(roles));
        entitlements = entitlements == null ? java.util.Collections.emptyList() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(entitlements));
    }
}
