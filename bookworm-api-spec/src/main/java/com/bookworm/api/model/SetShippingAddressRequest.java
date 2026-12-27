package com.bookworm.api.model;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

/**
 * @param addressId Must belong to the member and be serviceable.
 */
public record SetShippingAddressRequest(
        @NotNull UUID addressId
) {
}
