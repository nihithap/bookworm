package com.bookworm.api.model;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

/**
 * @param guestSessionId Must be an ACTIVE guest session (or one already converted by this member) that has a
 *       cart.
 */
public record MergeCartRequest(
        @NotNull UUID guestSessionId
) {
}
