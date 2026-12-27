package com.bookworm.contracts.port;

import com.bookworm.api.model.CartResponse;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** Ports implemented by the cart module. */
public final class CartPorts {

    private CartPorts() {
    }

    public interface CartPort {

        /** Adds to the member's active cart (creating it) and returns the cart. */
        CartResponse addItem(UUID memberId, UUID editionId, int quantity);
    }

    public interface GuestCartMergePort {

        /**
         * Merges the guest cart into the member's cart and marks the guest session converted.
         *
         * @return true when at least one line was moved; false when the guest session is unknown, expired,
         *         already converted or had an empty cart
         */
        boolean mergeIfPossible(UUID guestSessionId, UUID memberId);
    }

    public record CartLineSnapshot(UUID itemId, UUID editionId, int quantity, BigDecimal unitPriceAmount) {
    }

    public record CartSnapshot(UUID cartId, UUID memberId, UUID storeId, UUID currencyId,
                               List<CartLineSnapshot> lines) {
    }

    public interface CartCheckoutPort {

        /**
         * Moves the member's ACTIVE cart to CHECKING_OUT and returns its lines. Fails with
         * {@code CHECKOUT_CART_EMPTY} when there is no active cart or it has no lines.
         */
        CartSnapshot lockForCheckout(UUID memberId);

        /** CHECKING_OUT back to ACTIVE. No-op when the cart is in another status. */
        void unlock(UUID cartId);

        /** CHECKING_OUT to CONVERTED. */
        void markConverted(UUID cartId);
    }
}
