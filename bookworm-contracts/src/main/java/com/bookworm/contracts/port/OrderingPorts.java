package com.bookworm.contracts.port;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Ports implemented by the ordering module. Status values are enum names (strings) to keep modules decoupled. */
public final class OrderingPorts {

    private OrderingPorts() {
    }

    public record OrderLineView(UUID orderLineId, UUID editionId, UUID bookId, String title, String isbn13,
                                boolean digital, int quantity, BigDecimal unitPriceAmount) {
    }

    public record OrderView(UUID orderId, String orderNumber, UUID memberId, UUID storeId, UUID currencyId,
                            String status, BigDecimal grandTotalAmount, UUID shippingMethodId,
                            UUID shippingAddressId, List<OrderLineView> lines) {
    }

    public record ReturnLineView(UUID returnLineId, UUID orderLineId, int quantity) {
    }

    public record ReturnView(UUID returnId, String requestNumber, UUID orderId, UUID memberId, String status,
                             List<ReturnLineView> lines) {
    }

    public interface OrderQueryPort {

        Optional<OrderView> findOrder(UUID orderId);

        Optional<ReturnView> findReturn(UUID returnId);

        /** Order id of each order line; unknown lines are absent. */
        java.util.Map<UUID, UUID> orderIdsOfLines(java.util.Collection<UUID> orderLineIds);
    }

    public interface PurchaseVerificationPort {

        /** Id of a DELIVERED or COMPLETED order of the member that contains the book, if any. */
        Optional<UUID> deliveredOrderWithBook(UUID memberId, UUID bookId);
    }
}
