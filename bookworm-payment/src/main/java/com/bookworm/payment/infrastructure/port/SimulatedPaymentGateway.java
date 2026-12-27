package com.bookworm.payment.infrastructure.port;

import com.bookworm.payment.application.port.PaymentGatewayClient;
import com.bookworm.payment.config.PaymentProperties;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * In-process stand-in for a payment provider. It makes no network calls: orders and refunds always succeed,
 * and signatures are HMAC-SHA256 (hex) with {@code bookworm.payment.gateway-secret}.
 * <ul>
 *   <li>confirmation signature = HMAC(secret, gatewayOrderRef + "|" + gatewayPaymentRef)</li>
 *   <li>webhook signature = HMAC(secret, raw request body)</li>
 * </ul>
 * Tests and demo clients call {@link #sign(String)} to produce valid signatures.
 */
@Slf4j
@Component
public class SimulatedPaymentGateway implements PaymentGatewayClient {

    private final byte[] secret;

    public SimulatedPaymentGateway(PaymentProperties properties) {
        if (properties.gatewaySecret() == null || properties.gatewaySecret().length() < 16) {
            throw new IllegalStateException("bookworm.payment.gateway-secret must be set (at least 16 characters)");
        }
        this.secret = properties.gatewaySecret().getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public String createOrder(String reference, BigDecimal amount, String currencyCode) {
        String ref = "order_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        log.info("Simulated gateway order {} for {} {}", ref, amount, currencyCode);
        return ref;
    }

    @Override
    public boolean verifyConfirmation(String gatewayOrderRef, String gatewayPaymentRef, String signature) {
        return matches(sign(gatewayOrderRef + "|" + gatewayPaymentRef), signature);
    }

    @Override
    public boolean verifyWebhook(String rawBody, String signature) {
        return matches(sign(rawBody), signature);
    }

    @Override
    public String refund(String gatewayPaymentRef, BigDecimal amount, String idempotencyKey) {
        String ref = "rfnd_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        log.info("Simulated gateway refund {} of {} for payment {}", ref, amount, gatewayPaymentRef);
        return ref;
    }

    /** Hex HMAC-SHA256 of the text with the shared secret. */
    public String sign(String text) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(text.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean matches(String expected, String actual) {
        return actual != null && MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                actual.getBytes(StandardCharsets.UTF_8));
    }
}
