package com.bookworm.fulfilment.application.service;

import com.bookworm.api.model.CarrierRef;
import com.bookworm.api.model.ReturnShipmentItemResponse;
import com.bookworm.api.model.ReturnShipmentResponse;
import com.bookworm.api.model.ScheduleReturnPickupRequest;
import com.bookworm.common.error.DomainException;
import com.bookworm.common.error.ErrorCode;
import com.bookworm.common.event.DomainEventPublisher;
import com.bookworm.common.model.ActiveStatus;
import com.bookworm.common.persistence.Specs;
import com.bookworm.common.persistence.Versions;
import com.bookworm.common.security.CallerPrincipal;
import com.bookworm.contracts.event.Events.ReturnPickupScheduled;
import com.bookworm.contracts.event.Events.ReturnShipmentReceived;
import com.bookworm.contracts.port.OrderingPorts.OrderQueryPort;
import com.bookworm.contracts.port.OrderingPorts.OrderView;
import com.bookworm.contracts.port.OrderingPorts.ReturnLineView;
import com.bookworm.contracts.port.OrderingPorts.ReturnView;
import com.bookworm.fulfilment.domain.model.Carrier;
import com.bookworm.fulfilment.domain.model.ReturnShipment;
import com.bookworm.fulfilment.domain.model.ReturnShipmentItem;
import com.bookworm.fulfilment.domain.model.ReturnShipmentStatus;
import com.bookworm.fulfilment.domain.model.ReturnTrackingEvent;
import com.bookworm.fulfilment.domain.repository.CarrierRepository;
import com.bookworm.fulfilment.domain.repository.ReturnShipmentRepository;
import com.bookworm.fulfilment.domain.repository.ReturnTrackingEventRepository;
import com.bookworm.fulfilment.domain.service.FulfilmentCodes;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The parcel that carries a return back (SH7, SH15, SH16). There is at most one per return request. Scheduling
 * the pickup moves the return to PICKUP_SCHEDULED and receiving it moves the return to RECEIVED (both through
 * events handled by the ordering module).
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class ReturnShipmentService {

    private static final Set<ReturnShipmentStatus> RECEIVABLE = EnumSet.of(ReturnShipmentStatus.PICKUP_SCHEDULED,
            ReturnShipmentStatus.IN_TRANSIT);

    private final ReturnShipmentRepository returnShipments;
    private final ReturnTrackingEventRepository trackingEvents;
    private final CarrierRepository carriers;
    private final OrderQueryPort orders;
    private final DomainEventPublisher events;

    @Transactional(readOnly = true)
    public ReturnShipmentResponse get(CallerPrincipal caller, UUID returnId) {
        ReturnView ret = visibleReturn(caller, returnId);
        ReturnShipment rs = returnShipments.findByReturnRequestId(returnId)
                .orElseThrow(() -> DomainException.notFound("Return shipment"));
        return response(rs, ret);
    }

    /** SH15. The return must be APPROVED. The pickup address defaults to the order's shipping address. */
    public ReturnShipmentResponse schedulePickup(CallerPrincipal caller, UUID returnId, ScheduleReturnPickupRequest request) {
        ReturnView ret = orders.findReturn(returnId).orElseThrow(() -> DomainException.notFound("Return"));
        if (!"APPROVED".equals(ret.status())) {
            throw new DomainException(ErrorCode.RETURN_INVALID_STATE);
        }
        if (returnShipments.existsByReturnRequestId(returnId)) {
            throw new DomainException(ErrorCode.RETURN_PICKUP_ALREADY_SCHEDULED);
        }
        Carrier carrier = request.carrierCode() == null ? null : carriers.findByCode(request.carrierCode())
                .filter(c -> c.getStatus() == ActiveStatus.ACTIVE)
                .orElseThrow(() -> new DomainException(ErrorCode.CARRIER_NOT_FOUND));
        if (request.pickupScheduledFor() != null && request.pickupScheduledFor().isBefore(Instant.now().minus(1, ChronoUnit.HOURS))) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "pickupScheduledFor is in the past");
        }
        UUID pickupAddress = request.pickupAddressId() != null ? request.pickupAddressId()
                : orders.findOrder(ret.orderId()).map(OrderView::shippingAddressId).orElse(null);
        if (pickupAddress == null) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "pickupAddressId is required");
        }
        ReturnShipment rs = new ReturnShipment();
        rs.setReturnRequestId(returnId);
        rs.setReturnShipmentNumber(newNumber());
        rs.setPickupAddressId(pickupAddress);
        rs.setCarrier(carrier);
        rs.setPickupScheduledFor(request.pickupScheduledFor());
        for (ReturnLineView line : ret.lines()) {
            ReturnShipmentItem item = new ReturnShipmentItem();
            item.setReturnLineId(line.returnLineId());
            item.setQuantity(line.quantity());
            rs.addReturnShipmentItem(item);
        }
        returnShipments.saveAndFlush(rs);
        record(rs, ReturnShipmentStatus.PICKUP_SCHEDULED);
        log.info("Return shipment {} scheduled for return {} by {}", rs.getId(), returnId, caller.logId());
        events.publish(new ReturnPickupScheduled(returnId));
        return response(rs, ret);
    }

    /** SH16. The parcel arrived back at the warehouse. */
    public ReturnShipmentResponse receive(CallerPrincipal caller, UUID returnId, Long expectedVersion) {
        ReturnView ret = orders.findReturn(returnId).orElseThrow(() -> DomainException.notFound("Return"));
        ReturnShipment rs = returnShipments.findByReturnRequestId(returnId)
                .orElseThrow(() -> DomainException.notFound("Return shipment"));
        Versions.check(rs, expectedVersion);
        if (!RECEIVABLE.contains(rs.getStatus())) {
            throw new DomainException(ErrorCode.RETURN_SHIPMENT_INVALID_STATE);
        }
        rs.setStatus(ReturnShipmentStatus.RECEIVED);
        rs.setReceivedAt(Instant.now());
        returnShipments.saveAndFlush(rs);
        record(rs, ReturnShipmentStatus.RECEIVED);
        log.info("Return shipment {} received ({})", rs.getId(), caller.logId());
        events.publish(new ReturnShipmentReceived(returnId));
        return response(rs, ret);
    }

    // ------------------------------------------------------------------ helpers

    private void record(ReturnShipment rs, ReturnShipmentStatus status) {
        ReturnTrackingEvent t = new ReturnTrackingEvent();
        t.setReturnShipment(rs);
        t.setStatus(status);
        t.setOccurredAt(Instant.now());
        trackingEvents.save(t);
    }

    private String newNumber() {
        String n;
        do {
            n = FulfilmentCodes.number("RS");
        } while (returnShipments.existsByReturnShipmentNumber(n));
        return n;
    }

    private ReturnView visibleReturn(CallerPrincipal caller, UUID returnId) {
        ReturnView ret = orders.findReturn(returnId).orElseThrow(() -> DomainException.notFound("Return"));
        boolean staff = caller.isSystem() || caller.hasAnyRole("SUPPORT", "STORE_ADMIN");
        if (!staff && !(caller.isMember() && ret.memberId().equals(caller.memberId()))) {
            throw DomainException.notFound("Return");
        }
        return ret;
    }

    private ReturnShipmentResponse response(ReturnShipment rs, ReturnView ret) {
        Map<UUID, String> titleOfLine = new HashMap<>();
        orders.findOrder(ret.orderId()).ifPresent(o -> o.lines().forEach(l -> titleOfLine.put(l.orderLineId(), l.title())));
        Map<UUID, UUID> orderLineOfReturnLine = new HashMap<>();
        ret.lines().forEach(l -> orderLineOfReturnLine.put(l.returnLineId(), l.orderLineId()));
        List<ReturnShipmentItemResponse> items = rs.getItems().stream().map(i -> new ReturnShipmentItemResponse(
                i.getReturnLineId(), titleOfLine.get(orderLineOfReturnLine.get(i.getReturnLineId())), i.getQuantity())).toList();
        List<com.bookworm.api.model.ReturnTrackingEvent> timeline = trackingEvents.findAll(
                        Specs.<ReturnTrackingEvent>eq("returnShipment.id", rs.getId()), Sort.by("occurredAt")).stream()
                .map(t -> new com.bookworm.api.model.ReturnTrackingEvent(t.getStatus().name(), t.getLocation(), t.getOccurredAt()))
                .toList();
        Carrier c = rs.getCarrier();
        return new ReturnShipmentResponse(rs.getId(), rs.getReturnShipmentNumber(), rs.getReturnRequestId(),
                com.bookworm.api.model.ReturnShipmentStatus.valueOf(rs.getStatus().name()),
                c == null ? null : new CarrierRef(c.getCode(), c.getName()), rs.getTrackingNumber(),
                rs.getPickupScheduledFor(), rs.getReceivedAt(), items, timeline,
                rs.getVersion() == null ? null : rs.getVersion().intValue());
    }
}
