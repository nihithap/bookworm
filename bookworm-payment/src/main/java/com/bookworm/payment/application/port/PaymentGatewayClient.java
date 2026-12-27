package com.bookworm.payment.application.port;

import java.math.BigDecimal;

/**
 * What the payment module needs from a payment gateway. The shipped implementation is a simulator
 * ({@code SimulatedPaymentGateway}); a real provider replaces it by implementing this interface.
 * Every method may throw {@code DomainException(PAYMENT_GATEWAY_UNAVAILABLE)} when the provider fails.
 */
public interface PaymentGatewayClient {

    /** Registers the amount with the gateway and returns the gateway's order reference. */
    String createOrder(String reference, BigDecimal amount, String currencyCode);

    /** Checks the signature the client got from the gateway after paying. */
    boolean verifyConfirmation(String gatewayOrderRef, String gatewayPaymentRef, String signature);

    /** Checks the signature header of a webhook against the raw body. */
    boolean verifyWebhook(String rawBody, String signature);

    /** Refunds part of a captured payment and returns the gateway's refund reference. */
    String refund(String gatewayPaymentRef, BigDecimal amount, String idempotencyKey);
}
