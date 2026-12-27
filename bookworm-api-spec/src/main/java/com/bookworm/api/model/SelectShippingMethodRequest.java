package com.bookworm.api.model;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * @param shippingMethodCode One of the methods offered for the address, for example `STANDARD` or `EXPRESS`.
 */
public record SelectShippingMethodRequest(
        @NotNull @Pattern(regexp = "^[A-Z0-9_]{2,30}$") String shippingMethodCode
) {
}
