package com.bookworm.ordering.domain.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.stereotype.Component;

/**
 * Money arithmetic for checkout and orders. Prices are tax-inclusive (store policy
 * {@code taxInclusivePricing}), so tax is always zero and {@code total = subtotal + shipping - discounts}.
 */
@Component
public class PricingCalculator {

    /** Amounts of one priced basket. All values have scale 2. */
    public record Pricing(BigDecimal subtotal, BigDecimal tax, BigDecimal shipping, BigDecimal couponDiscount,
                          BigDecimal pointsDiscount) {

        public BigDecimal total() {
            return subtotal.add(tax).add(shipping).subtract(couponDiscount).subtract(pointsDiscount);
        }
    }

    public BigDecimal lineTotal(int quantity, BigDecimal unitPrice) {
        return unitPrice.multiply(BigDecimal.valueOf(quantity)).setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * Shipping actually charged: zero when nothing ships, when a free-shipping coupon applies or when the
     * subtotal reaches the store's threshold; otherwise the selected method's rate (zero while none is selected).
     */
    public BigDecimal shipping(boolean shippingRequired, BigDecimal methodRate, BigDecimal subtotal,
                               BigDecimal freeShippingThreshold, boolean freeShippingCoupon) {
        if (!shippingRequired || methodRate == null || freeShippingCoupon) {
            return BigDecimal.ZERO.setScale(2);
        }
        if (freeShippingThreshold != null && subtotal.compareTo(freeShippingThreshold) >= 0) {
            return BigDecimal.ZERO.setScale(2);
        }
        return methodRate.setScale(2, RoundingMode.HALF_UP);
    }

    public BigDecimal pointsDiscount(int points, BigDecimal pointValue) {
        if (points <= 0 || pointValue == null) {
            return BigDecimal.ZERO.setScale(2);
        }
        return pointValue.multiply(BigDecimal.valueOf(points)).setScale(2, RoundingMode.HALF_UP);
    }

    public Pricing price(BigDecimal subtotal, BigDecimal shipping, BigDecimal couponDiscount, BigDecimal pointsDiscount) {
        return new Pricing(subtotal.setScale(2, RoundingMode.HALF_UP), BigDecimal.ZERO.setScale(2),
                shipping.setScale(2, RoundingMode.HALF_UP), couponDiscount.setScale(2, RoundingMode.HALF_UP),
                pointsDiscount.setScale(2, RoundingMode.HALF_UP));
    }
}
