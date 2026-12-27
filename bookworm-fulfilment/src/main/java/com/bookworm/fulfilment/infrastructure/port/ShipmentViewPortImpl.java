package com.bookworm.fulfilment.infrastructure.port;

import com.bookworm.api.model.OrderShipmentRef;
import com.bookworm.contracts.port.FulfilmentPorts.ShipmentViewPort;
import com.bookworm.fulfilment.domain.model.Shipment;
import com.bookworm.fulfilment.domain.repository.ShipmentRepository;
import com.bookworm.fulfilment.web.mapper.ShipmentMapper;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Shipments of an order, as the ordering module shows them on an order. */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ShipmentViewPortImpl implements ShipmentViewPort {

    private final ShipmentRepository shipments;
    private final ShipmentMapper mapper;

    @Override
    public List<OrderShipmentRef> shipmentsOfOrder(UUID orderId) {
        return mapper.toOrderShipmentRefList(shipments.findByOrderId(orderId).stream()
                .sorted(Comparator.comparing(Shipment::getCreatedAt)).toList());
    }
}
