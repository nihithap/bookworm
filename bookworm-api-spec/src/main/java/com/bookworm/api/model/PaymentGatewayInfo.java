package com.bookworm.api.model;

import jakarta.validation.constraints.NotNull;

import java.util.Map;

/**
 * @param gatewayOrderRef May be {@code null}.
 * @param redirectUrl May be {@code null}.
 * @param clientPayload Gateway-specific data for the client checkout widget. May be {@code null}.
 */
public record PaymentGatewayInfo(
        @NotNull String code,
        String gatewayOrderRef,
        String redirectUrl,
        Map<String, Object> clientPayload
) {
    public PaymentGatewayInfo {
        clientPayload = clientPayload == null ? java.util.Collections.emptyMap() : java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(clientPayload));
    }
}
