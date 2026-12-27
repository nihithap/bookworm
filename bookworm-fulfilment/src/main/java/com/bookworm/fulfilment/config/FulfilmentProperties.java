package com.bookworm.fulfilment.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings of the fulfilment module ({@code bookworm.fulfilment.*}).
 *
 * @param carrierWebhookSecret HMAC-SHA256 key that carriers sign webhook bodies with. When empty, every carrier
 *                             webhook is refused.
 * @param downloadSecret       HMAC key for download links. When empty, a random key is made at start-up, so links
 *                             issued before a restart stop working (they live five minutes anyway).
 * @param downloadBaseUrl      prefix of download links
 * @param maxDownloads         downloads allowed per eBook purchase
 * @param downloadLinkMinutes  life of a download link
 */
@ConfigurationProperties(prefix = "bookworm.fulfilment")
public record FulfilmentProperties(
        String carrierWebhookSecret,
        String downloadSecret,
        @DefaultValue("/downloads") String downloadBaseUrl,
        @DefaultValue("5") int maxDownloads,
        @DefaultValue("5") int downloadLinkMinutes) {
}
