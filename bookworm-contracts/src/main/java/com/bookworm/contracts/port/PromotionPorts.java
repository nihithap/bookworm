package com.bookworm.contracts.port;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Ports implemented by the promotion module (coupons and gift points). */
public final class PromotionPorts {

    private PromotionPorts() {
    }

    /** One order line as the coupon rules see it. {@code categoryIds} includes ancestor categories. */
    public record CouponLine(UUID bookId, Set<UUID> categoryIds, BigDecimal lineTotal) {
    }

    /**
     * @param discount     money off the goods, already capped by {@code maxDiscountAmount} and the eligible subtotal
     * @param freeShipping true for a FREE_SHIPPING coupon; {@code discount} is then zero
     */
    public record CouponQuote(UUID couponId, String code, String description, BigDecimal discount,
                              boolean freeShipping) {
    }

    public interface CouponPort {

        /** Validates a code typed by the member. Throws a {@code COUPON_*} error when it cannot be used. */
        CouponQuote validate(String code, UUID memberId, UUID storeId, UUID currencyId, List<CouponLine> lines);

        /** Same rules for a coupon already attached to a checkout session. */
        CouponQuote revalidate(UUID couponId, UUID memberId, UUID storeId, UUID currencyId, List<CouponLine> lines);

        /** RESERVED redemption for the order. Counts against the usage limits. Returns the redemption id. */
        UUID reserve(UUID couponId, UUID memberId, UUID orderId, BigDecimal discount);

        /** Code of the coupon behind a redemption, or null when unknown. */
        String codeOfRedemption(UUID redemptionId);

        /** RESERVED to REDEEMED. No-op when the order has no reserved redemption. */
        void redeem(UUID orderId);

        /** RESERVED to RELEASED, or REDEEMED to REVERSED. No-op when the order has none. */
        void release(UUID orderId);
    }

    public interface GiftPointsPort {

        /** Balance minus held points. */
        int available(UUID memberId);

        /** Holds points for the order. Fails with {@code GIFT_POINTS_INSUFFICIENT}. */
        void reserve(UUID memberId, UUID orderId, int points);

        /** Held points become spent. */
        void redeem(UUID orderId);

        /** Held points go back to the balance. No-op when nothing is held for the order. */
        void release(UUID orderId);

        /** Credits earned points. Idempotent per order. */
        void earn(UUID memberId, UUID orderId, int points);
    }
}
