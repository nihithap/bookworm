package com.bookworm.cart.infrastructure.port;

import com.bookworm.api.model.CartResponse;
import com.bookworm.cart.application.service.CartService;
import com.bookworm.cart.domain.model.Cart;
import com.bookworm.cart.domain.model.CartItem;
import com.bookworm.contracts.port.CartPorts.CartCheckoutPort;
import com.bookworm.contracts.port.CartPorts.CartLineSnapshot;
import com.bookworm.contracts.port.CartPorts.CartPort;
import com.bookworm.contracts.port.CartPorts.CartSnapshot;
import com.bookworm.contracts.port.CartPorts.GuestCartMergePort;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** The cart module's ports. Each call joins the caller's transaction. */
@Component
@RequiredArgsConstructor
@Transactional
public class CartPortsImpl implements CartPort, GuestCartMergePort, CartCheckoutPort {

    private final CartService carts;

    @Override
    public CartResponse addItem(UUID memberId, UUID editionId, int quantity) {
        return carts.addItemForMember(memberId, editionId, quantity);
    }

    @Override
    public boolean mergeIfPossible(UUID guestSessionId, UUID memberId) {
        return carts.mergeGuestCart(memberId, guestSessionId);
    }

    @Override
    public CartSnapshot lockForCheckout(UUID memberId) {
        Cart c = carts.lockForCheckout(memberId);
        return new CartSnapshot(c.getId(), memberId, c.getStoreId(), c.getCurrencyId(), c.getItems().stream()
                .map((CartItem i) -> new CartLineSnapshot(i.getId(), i.getEditionId(), i.getQuantity(), i.getUnitPriceAmount()))
                .toList());
    }

    @Override
    public void unlock(UUID cartId) {
        carts.unlock(cartId);
    }

    @Override
    public void markConverted(UUID cartId) {
        carts.markConverted(cartId);
    }
}
