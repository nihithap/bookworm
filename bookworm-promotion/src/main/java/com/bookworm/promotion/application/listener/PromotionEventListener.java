package com.bookworm.promotion.application.listener;

import com.bookworm.contracts.event.Events.OrderCancelled;
import com.bookworm.contracts.event.Events.OrderConfirmed;
import com.bookworm.contracts.port.OrderingPorts.OrderQueryPort;
import com.bookworm.contracts.port.StorePolicyPort;
import com.bookworm.promotion.application.service.CouponService;
import com.bookworm.promotion.application.service.GiftPointsService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Reacts to order events inside the publisher's transaction. */
@Slf4j
@Component
@RequiredArgsConstructor
public class PromotionEventListener {

    private final CouponService coupons;
    private final GiftPointsService points;
    private final OrderQueryPort orders;
    private final StorePolicyPort storePolicy;

    /** Spends the order's coupon and held points, then credits the points the order earns. */
    @EventListener
    public void on(OrderConfirmed e) {
        coupons.redeem(e.orderId());
        points.redeem(e.orderId());
        orders.findOrder(e.orderId()).ifPresent(o -> {
            BigDecimal rate = storePolicy.forStore(o.storeId()).pointsEarnRate();
            int earned = o.grandTotalAmount().multiply(rate).setScale(0, RoundingMode.FLOOR).intValue();
            points.earn(e.memberId(), e.orderId(), earned);
        });
    }

    @EventListener
    public void on(OrderCancelled e) {
        coupons.release(e.orderId());
        points.release(e.orderId());
    }
}
