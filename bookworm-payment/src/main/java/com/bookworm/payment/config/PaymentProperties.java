package com.bookworm.payment.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings of the payment module ({@code bookworm.payment.*}).
 *
 * @param gatewayCode   code of the gateway used for CARD, UPI and NET_BANKING; the row is created on first use
 * @param gatewaySecret HMAC key shared with the simulated gateway, at least 16 characters. No default.
 */
@ConfigurationProperties(prefix = "bookworm.payment")
public record PaymentProperties(
        @DefaultValue("SIM") String gatewayCode,
        String gatewaySecret) {
}
