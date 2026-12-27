package com.bookworm.fulfilment.domain.model;

import com.bookworm.common.persistence.AuditedEntity;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/** Maps {@code fulfilment.shipment}. */
@Entity
@Table(name = "shipment", schema = "fulfilment")
@SQLDelete(sql = "UPDATE fulfilment.shipment SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class Shipment extends AuditedEntity {

    /** Logical reference (ordering.customer_order); no database FK. */
    @Column(name = "order_id", nullable = false)
    private UUID orderId;

    @Column(name = "shipment_number", nullable = false, length = 30)
    private String shipmentNumber;

    /** Logical reference (ordering.order_address); no database FK. */
    @Column(name = "shipping_address_id", nullable = false)
    private UUID shippingAddressId;

    /** FK shipping_method_id to fulfilment.shipping_method. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "shipping_method_id", nullable = false)
    private ShippingMethod shippingMethod;

    /** FK carrier_id to fulfilment.carrier. */
    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "carrier_id")
    private Carrier carrier;

    @Column(name = "tracking_number", length = 60)
    private String trackingNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private ShipmentStatus status = ShipmentStatus.CREATED;

    @Column(name = "estimated_delivery_from")
    private LocalDate estimatedDeliveryFrom;

    @Column(name = "estimated_delivery_to")
    private LocalDate estimatedDeliveryTo;

    @Column(name = "handed_over_at")
    private Instant handedOverAt;

    @Column(name = "delivered_at")
    private Instant deliveredAt;

    /** Owned fulfilment.shipment_item rows; cascade and orphan removal follow the aggregate boundary. */
    @OneToMany(mappedBy = "shipment", cascade = CascadeType.ALL, orphanRemoval = true)
    @Setter(AccessLevel.NONE)
    private Set<ShipmentItem> items = new LinkedHashSet<>();

    public void addShipmentItem(ShipmentItem child) {
        items.add(child);
        child.setShipment(this);
    }

    public void removeShipmentItem(ShipmentItem child) {
        items.remove(child);
        child.setShipment(null);
    }
}
