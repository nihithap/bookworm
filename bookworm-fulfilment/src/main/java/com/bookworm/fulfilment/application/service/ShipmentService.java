package com.bookworm.fulfilment.application.service;

import com.bookworm.api.model.CancelShipmentRequest;
import com.bookworm.api.model.CarrierRef;
import com.bookworm.api.model.CreateShipmentItem;
import com.bookworm.api.model.CreateShipmentRequest;
import com.bookworm.api.model.HandOverShipmentRequest;
import com.bookworm.api.model.ShipmentItemResponse;
import com.bookworm.api.model.ShipmentResponse;
import com.bookworm.api.model.TrackingEvent;
import com.bookworm.api.model.TrackingResponse;
import com.bookworm.common.error.DomainException;
import com.bookworm.common.error.ErrorCode;
import com.bookworm.common.event.DomainEventPublisher;
import com.bookworm.common.model.ActiveStatus;
import com.bookworm.common.persistence.Versions;
import com.bookworm.common.security.CallerPrincipal;
import com.bookworm.contracts.event.Events.ShipmentDelivered;
import com.bookworm.contracts.event.Events.ShipmentHandedOver;
import com.bookworm.contracts.port.OrderingPorts.OrderLineView;
import com.bookworm.contracts.port.OrderingPorts.OrderQueryPort;
import com.bookworm.contracts.port.OrderingPorts.OrderView;
import com.bookworm.fulfilment.config.FulfilmentProperties;
import com.bookworm.fulfilment.domain.model.Carrier;
import com.bookworm.fulfilment.domain.model.Shipment;
import com.bookworm.fulfilment.domain.model.ShipmentItem;
import com.bookworm.fulfilment.domain.model.ShipmentStatus;
import com.bookworm.fulfilment.domain.model.ShippingMethod;
import com.bookworm.fulfilment.domain.repository.CarrierRepository;
import com.bookworm.fulfilment.domain.repository.ShipmentRepository;
import com.bookworm.fulfilment.domain.repository.ShippingMethodRepository;
import com.bookworm.fulfilment.domain.repository.TrackingEventRepository;
import com.bookworm.fulfilment.domain.service.FulfilmentCodes;
import com.bookworm.common.persistence.Specs;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Shipments of an order (SH4 to SH6 and SH10 to SH14).
 *
 * <p>Flow: CREATED, READY_TO_SHIP, HANDED_OVER (carrier and tracking number set; the order becomes SHIPPED),
 * then the carrier's webhook moves it through IN_TRANSIT and OUT_FOR_DELIVERY to DELIVERED. A line can be split
 * over several shipments; shipped quantity never exceeds ordered quantity. The order becomes DELIVERED when
 * every physical unit has been delivered.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class ShipmentService {

    private static final Set<String> SHIPPABLE_ORDER = Set.of("CONFIRMED", "SHIPPED");
    private static final Set<ShipmentStatus> CANCELLABLE = EnumSet.of(ShipmentStatus.CREATED, ShipmentStatus.READY_TO_SHIP);
    /** Order in which the carrier reports; a report with a lower or equal rank than the current status is informational. */
    private static final Map<ShipmentStatus, Integer> RANK = Map.of(
            ShipmentStatus.HANDED_OVER, 1, ShipmentStatus.IN_TRANSIT, 2, ShipmentStatus.OUT_FOR_DELIVERY, 3,
            ShipmentStatus.DELIVERY_FAILED, 4, ShipmentStatus.DELIVERED, 5, ShipmentStatus.RETURNED_TO_SENDER, 5);
    private static final Set<ShipmentStatus> CARRIER_REPORTED = RANK.keySet();

    private final ShipmentRepository shipments;
    private final TrackingEventRepository trackingEvents;
    private final ShippingMethodRepository methods;
    private final CarrierRepository carriers;
    private final OrderQueryPort orders;
    private final FulfilmentProperties properties;
    private final DomainEventPublisher events;

    // ------------------------------------------------------------------ SH4 to SH6

    @Transactional(readOnly = true)
    public List<ShipmentResponse> listForOrder(CallerPrincipal caller, UUID orderId) {
        OrderView order = visibleOrder(caller, orderId);
        return shipments.findByOrderId(orderId).stream().sorted(Comparator.comparing(Shipment::getCreatedAt))
                .map(s -> response(s, order)).toList();
    }

    @Transactional(readOnly = true)
    public ShipmentResponse get(CallerPrincipal caller, UUID shipmentId) {
        Shipment s = require(shipmentId);
        return response(s, visibleOrder(caller, s.getOrderId()));
    }

    @Transactional(readOnly = true)
    public TrackingResponse tracking(CallerPrincipal caller, UUID shipmentId) {
        Shipment s = require(shipmentId);
        visibleOrder(caller, s.getOrderId());
        List<TrackingEvent> timeline = trackingEvents.findAll(
                        Specs.<com.bookworm.fulfilment.domain.model.TrackingEvent>eq("shipment.id", shipmentId),
                        org.springframework.data.domain.Sort.by(org.springframework.data.domain.Sort.Direction.DESC, "occurredAt"))
                .stream().map(t -> new TrackingEvent(t.getStatus().name(), t.getDescription(), t.getLocation(), t.getOccurredAt()))
                .toList();
        return new TrackingResponse(s.getId(), com.bookworm.api.model.ShipmentStatus.valueOf(s.getStatus().name()),
                s.getTrackingNumber(), trackingUrl(s), timeline);
    }

    // ------------------------------------------------------------------ SH10

    public ShipmentResponse create(CallerPrincipal caller, UUID orderId, CreateShipmentRequest request) {
        OrderView order = orders.findOrder(orderId).orElseThrow(() -> DomainException.notFound("Order"));
        if (!SHIPPABLE_ORDER.contains(order.status()) || order.shippingAddressId() == null) {
            throw new DomainException(ErrorCode.SHIPMENT_ORDER_NOT_SHIPPABLE);
        }
        ShippingMethod method = (request.shippingMethodCode() != null
                ? methods.findByCode(request.shippingMethodCode()) : methods.findById(order.shippingMethodId()))
                .filter(m -> m.getStatus() == ActiveStatus.ACTIVE)
                .orElseThrow(() -> new DomainException(ErrorCode.SHIPPING_METHOD_NOT_FOUND));

        Map<UUID, Integer> wanted = new LinkedHashMap<>();
        for (CreateShipmentItem item : request.items()) {
            wanted.merge(item.orderLineId(), item.quantity(), Integer::sum);
        }
        Map<UUID, Integer> alreadyShipped = new java.util.HashMap<>();
        for (Shipment other : shipments.findByOrderId(orderId)) {
            if (other.getStatus() != ShipmentStatus.CANCELLED) {
                other.getItems().forEach(i -> alreadyShipped.merge(i.getOrderLineId(), i.getQuantity(), Integer::sum));
            }
        }
        Shipment s = new Shipment();
        s.setOrderId(orderId);
        s.setShippingAddressId(order.shippingAddressId());
        s.setShippingMethod(method);
        s.setShipmentNumber(newNumber());
        for (Map.Entry<UUID, Integer> e : wanted.entrySet()) {
            OrderLineView line = order.lines().stream().filter(l -> l.orderLineId().equals(e.getKey())).findFirst()
                    .filter(l -> !l.digital())
                    .orElseThrow(() -> new DomainException(ErrorCode.SHIPMENT_LINE_INVALID, "Line not shippable: " + e.getKey()));
            if (e.getValue() + alreadyShipped.getOrDefault(line.orderLineId(), 0) > line.quantity()) {
                throw new DomainException(ErrorCode.SHIPMENT_QUANTITY_EXCEEDED, "Too many units for line " + line.orderLineId());
            }
            ShipmentItem item = new ShipmentItem();
            item.setOrderLineId(line.orderLineId());
            item.setQuantity(e.getValue());
            s.addShipmentItem(item);
        }
        shipments.saveAndFlush(s);
        record(s, ShipmentStatus.CREATED, "Shipment created", Instant.now());
        log.info("Shipment {} created for order {} by {}", s.getId(), orderId, caller.logId());
        return response(s, order);
    }

    // ------------------------------------------------------------------ SH11 to SH13

    public ShipmentResponse markReady(CallerPrincipal caller, UUID shipmentId, Long expectedVersion) {
        Shipment s = require(shipmentId);
        Versions.check(s, expectedVersion);
        if (s.getStatus() != ShipmentStatus.CREATED) {
            throw new DomainException(ErrorCode.SHIPMENT_INVALID_STATE);
        }
        s.setStatus(ShipmentStatus.READY_TO_SHIP);
        shipments.saveAndFlush(s);
        record(s, ShipmentStatus.READY_TO_SHIP, "Packed and ready", Instant.now());
        log.info("Shipment {} ready to ship ({})", shipmentId, caller.logId());
        return response(s);
    }

    public ShipmentResponse handOver(CallerPrincipal caller, UUID shipmentId, HandOverShipmentRequest request,
                                     Long expectedVersion) {
        Shipment s = require(shipmentId);
        Versions.check(s, expectedVersion);
        if (s.getStatus() != ShipmentStatus.READY_TO_SHIP) {
            throw new DomainException(ErrorCode.SHIPMENT_INVALID_STATE);
        }
        Carrier carrier = activeCarrier(request.carrierCode());
        if (shipments.findByCarrierIdAndTrackingNumber(carrier.getId(), request.trackingNumber())
                .filter(o -> !o.getId().equals(shipmentId)).isPresent()) {
            throw new DomainException(ErrorCode.SHIPMENT_TRACKING_NUMBER_EXISTS);
        }
        if (request.estimatedDeliveryFrom() != null && request.estimatedDeliveryTo() != null
                && request.estimatedDeliveryTo().isBefore(request.estimatedDeliveryFrom())) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "estimatedDeliveryTo must not be before estimatedDeliveryFrom");
        }
        Instant now = Instant.now();
        s.setCarrier(carrier);
        s.setTrackingNumber(request.trackingNumber());
        s.setEstimatedDeliveryFrom(request.estimatedDeliveryFrom());
        s.setEstimatedDeliveryTo(request.estimatedDeliveryTo());
        s.setHandedOverAt(now);
        s.setStatus(ShipmentStatus.HANDED_OVER);
        shipments.saveAndFlush(s);
        record(s, ShipmentStatus.HANDED_OVER, "Handed over to " + carrier.getName(), now);
        log.info("Shipment {} handed over to carrier {} ({})", shipmentId, carrier.getCode(), caller.logId());
        events.publish(new ShipmentHandedOver(s.getOrderId(), s.getId()));
        return response(s);
    }

    public ShipmentResponse cancel(CallerPrincipal caller, UUID shipmentId, CancelShipmentRequest request, Long expectedVersion) {
        Shipment s = require(shipmentId);
        Versions.check(s, expectedVersion);
        if (!CANCELLABLE.contains(s.getStatus())) {
            throw new DomainException(ErrorCode.SHIPMENT_INVALID_STATE);
        }
        s.setStatus(ShipmentStatus.CANCELLED);
        shipments.saveAndFlush(s);
        record(s, ShipmentStatus.CANCELLED, request == null || request.reason() == null ? "Cancelled" : request.reason(),
                Instant.now());
        log.info("Shipment {} cancelled by {}", shipmentId, caller.logId());
        return response(s);
    }

    /** Called when the order is cancelled: unshipped shipments are closed. */
    public void cancelUnshipped(UUID orderId) {
        for (Shipment s : shipments.findByOrderId(orderId)) {
            if (CANCELLABLE.contains(s.getStatus())) {
                s.setStatus(ShipmentStatus.CANCELLED);
                shipments.saveAndFlush(s);
                record(s, ShipmentStatus.CANCELLED, "Order cancelled", Instant.now());
                log.info("Shipment {} cancelled with its order", s.getId());
            }
        }
    }

    // ------------------------------------------------------------------ SH14

    /**
     * Applies one carrier status report. The body is signed with HMAC-SHA256 (hex, header value) using
     * {@code bookworm.fulfilment.carrier-webhook-secret}. Expected JSON keys: {@code trackingNumber},
     * {@code statusCode} (IN_TRANSIT, OUT_FOR_DELIVERY, DELIVERED, DELIVERY_FAILED or RETURNED_TO_SENDER),
     * {@code occurredAt} (ISO-8601, optional), {@code location}, {@code description}. A repeated report, an
     * unknown shipment or an unknown status code is acknowledged and ignored; a report that would move the
     * shipment backwards is stored in the timeline only.
     */
    public void receiveWebhook(String carrierCode, String rawBody, String signature, Map<String, Object> payload) {
        Carrier carrier = carriers.findByCode(carrierCode).filter(c -> c.getStatus() == ActiveStatus.ACTIVE)
                .orElseThrow(() -> new DomainException(ErrorCode.CARRIER_NOT_FOUND));
        String secret = properties.carrierWebhookSecret();
        if (secret == null || secret.isBlank()
                || !FulfilmentCodes.sameSignature(FulfilmentCodes.hmac(secret, rawBody), signature)) {
            log.warn("Carrier webhook from {} rejected: bad signature", carrierCode);
            throw new DomainException(ErrorCode.SHIPPING_WEBHOOK_SIGNATURE_INVALID);
        }
        String tracking = text(payload.get("trackingNumber"));
        ShipmentStatus status = reported(text(payload.get("statusCode")));
        Shipment s = tracking == null ? null : shipments.findByCarrierIdAndTrackingNumber(carrier.getId(), tracking).orElse(null);
        if (s == null || status == null) {
            log.info("Carrier webhook from {} ignored (unknown shipment or status)", carrierCode);
            return;
        }
        Instant at = occurredAt(payload.get("occurredAt"));
        String code = status.name();
        if (trackingEvents.existsByShipmentIdAndCarrierStatusCodeAndOccurredAt(s.getId(), code, at)) {
            log.info("Carrier event for shipment {} already received", s.getId());
            return;
        }
        record(s, status, text(payload.get("description")), at, code, text(payload.get("location")));
        if (!forward(s.getStatus(), status)) {
            log.info("Carrier event {} for shipment {} stored only (current {})", status, s.getId(), s.getStatus());
            return;
        }
        s.setStatus(status);
        if (status == ShipmentStatus.DELIVERED) {
            s.setDeliveredAt(at);
        }
        shipments.saveAndFlush(s);
        log.info("Shipment {} is now {}", s.getId(), status);
        if (status == ShipmentStatus.DELIVERED) {
            events.publish(new ShipmentDelivered(s.getOrderId(), s.getId(), orderFullyDelivered(s.getOrderId())));
        }
    }

    private static boolean forward(ShipmentStatus current, ShipmentStatus next) {
        if (!RANK.containsKey(current)) {
            return false;
        }
        if (current == ShipmentStatus.DELIVERY_FAILED) {
            return next == ShipmentStatus.OUT_FOR_DELIVERY || next == ShipmentStatus.DELIVERED
                    || next == ShipmentStatus.RETURNED_TO_SENDER;
        }
        return current != ShipmentStatus.DELIVERED && current != ShipmentStatus.RETURNED_TO_SENDER
                && RANK.get(next) > RANK.get(current);
    }

    private static ShipmentStatus reported(String code) {
        if (code == null) {
            return null;
        }
        try {
            ShipmentStatus s = ShipmentStatus.valueOf(code.trim().toUpperCase());
            return CARRIER_REPORTED.contains(s) && s != ShipmentStatus.HANDED_OVER ? s : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static Instant occurredAt(Object value) {
        if (value == null) {
            return Instant.now();
        }
        try {
            return Instant.parse(value.toString());
        } catch (DateTimeParseException e) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "occurredAt must be an ISO-8601 instant");
        }
    }

    private boolean orderFullyDelivered(UUID orderId) {
        OrderView order = orders.findOrder(orderId).orElse(null);
        if (order == null) {
            return false;
        }
        List<Shipment> live = shipments.findByOrderId(orderId).stream().filter(x -> x.getStatus() != ShipmentStatus.CANCELLED).toList();
        if (live.isEmpty() || live.stream().anyMatch(x -> x.getStatus() != ShipmentStatus.DELIVERED)) {
            return false;
        }
        int ordered = order.lines().stream().filter(l -> !l.digital()).mapToInt(OrderLineView::quantity).sum();
        int shipped = live.stream().flatMap(x -> x.getItems().stream()).mapToInt(ShipmentItem::getQuantity).sum();
        return shipped >= ordered;
    }

    // ------------------------------------------------------------------ helpers

    private void record(Shipment s, ShipmentStatus status, String description, Instant at) {
        record(s, status, description, at, null, null);
    }

    private void record(Shipment s, ShipmentStatus status, String description, Instant at, String carrierStatusCode,
                        String location) {
        com.bookworm.fulfilment.domain.model.TrackingEvent t = new com.bookworm.fulfilment.domain.model.TrackingEvent();
        t.setShipment(s);
        t.setStatus(status);
        t.setDescription(description);
        t.setOccurredAt(at);
        t.setCarrierStatusCode(carrierStatusCode);
        t.setLocation(location);
        trackingEvents.save(t);
    }

    private String newNumber() {
        String n;
        do {
            n = FulfilmentCodes.number("SH");
        } while (shipments.existsByShipmentNumber(n));
        return n;
    }

    private Carrier activeCarrier(String code) {
        return carriers.findByCode(code).filter(c -> c.getStatus() == ActiveStatus.ACTIVE)
                .orElseThrow(() -> new DomainException(ErrorCode.CARRIER_NOT_FOUND));
    }

    private Shipment require(UUID id) {
        return shipments.findWithDetailsById(id).orElseThrow(() -> DomainException.notFound("Shipment"));
    }

    /** Staff see every order; a member sees only their own. Others get 404. */
    private OrderView visibleOrder(CallerPrincipal caller, UUID orderId) {
        OrderView order = orders.findOrder(orderId).orElseThrow(() -> DomainException.notFound("Order"));
        boolean staff = caller.isSystem() || caller.hasAnyRole("SUPPORT", "STORE_ADMIN");
        if (!staff && !(caller.isMember() && order.memberId().equals(caller.memberId()))) {
            throw DomainException.notFound("Order");
        }
        return order;
    }

    private ShipmentResponse response(Shipment s) {
        return response(s, orders.findOrder(s.getOrderId()).orElse(null));
    }

    private ShipmentResponse response(Shipment s, OrderView order) {
        Map<UUID, String> titles = new java.util.HashMap<>();
        if (order != null) {
            order.lines().forEach(l -> titles.put(l.orderLineId(), l.title()));
        }
        List<ShipmentItemResponse> items = s.getItems().stream()
                .map(i -> new ShipmentItemResponse(i.getOrderLineId(), titles.get(i.getOrderLineId()), i.getQuantity())).toList();
        Carrier c = s.getCarrier();
        return new ShipmentResponse(s.getId(), s.getShipmentNumber(), s.getOrderId(),
                com.bookworm.api.model.ShipmentStatus.valueOf(s.getStatus().name()),
                new CarrierRef(s.getShippingMethod().getCode(), s.getShippingMethod().getName()),
                c == null ? null : new CarrierRef(c.getCode(), c.getName()), s.getTrackingNumber(), trackingUrl(s), items,
                s.getEstimatedDeliveryFrom(), s.getEstimatedDeliveryTo(), s.getHandedOverAt(), s.getDeliveredAt(),
                s.getVersion() == null ? null : s.getVersion().intValue(), s.getCreatedAt());
    }

    /** The carrier's template with {@code {trackingNumber}} replaced, or null. */
    private static String trackingUrl(Shipment s) {
        Carrier c = s.getCarrier();
        if (c == null || c.getTrackingUrlTemplate() == null || s.getTrackingNumber() == null) {
            return null;
        }
        return c.getTrackingUrlTemplate().replace("{trackingNumber}", s.getTrackingNumber());
    }

    private static String text(Object o) {
        return o == null ? null : o.toString();
    }
}
