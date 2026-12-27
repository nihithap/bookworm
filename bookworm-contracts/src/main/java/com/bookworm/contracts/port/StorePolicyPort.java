package com.bookworm.contracts.port;

import java.math.BigDecimal;
import java.util.UUID;

/** The effective store policy. Owned by the store module. */
public interface StorePolicyPort {

    /**
     * @param returnWindowDays        null when returns are not time-limited
     * @param freeShippingThreshold   null when free shipping is not offered
     * @param giftPointValue          money value of one gift point
     * @param pointsEarnRate          points earned per currency unit paid
     */
    record PolicyView(UUID storeId, String storeCode, UUID currencyId, boolean returnAllowed,
                      Integer returnWindowDays, BigDecimal freeShippingThreshold, boolean codAllowed,
                      boolean taxInclusivePricing, int maxItemQuantityPerLine,
                      BigDecimal giftPointValue, BigDecimal pointsEarnRate) {
    }

    /** Policy of the store a request runs in when the caller names none. */
    PolicyView defaultStorePolicy();

    PolicyView forStore(UUID storeId);
}
