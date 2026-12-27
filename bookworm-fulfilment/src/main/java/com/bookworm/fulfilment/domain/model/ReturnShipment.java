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
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/** Maps {@code fulfilment.return_shipment}. */
@Entity
@Table(name = "return_shipment", schema = "fulfilment")
@SQLDelete(sql = "UPDATE fulfilment.return_shipment SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class ReturnShipment extends AuditedEntity {

    /** Logical reference (ordering.return_request); no database FK. */
    @Column(name = "return_request_id", nullable = false)
    private UUID returnRequestId;

    @Column(name = "return_shipment_number", nullable = false, length = 30)
    private String returnShipmentNumber;

    /** Logical reference (ordering.order_address); no database FK. */
    @Column(name = "pickup_address_id", nullable = false)
    private UUID pickupAddressId;

    /** FK carrier_id to fulfilment.carrier. */
    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "carrier_id")
    private Carrier carrier;

    @Column(name = "tracking_number", length = 60)
    private String trackingNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private ReturnShipmentStatus status = ReturnShipmentStatus.PICKUP_SCHEDULED;

    @Column(name = "pickup_scheduled_for")
    private Instant pickupScheduledFor;

    @Column(name = "received_at")
    private Instant receivedAt;

    /** Owned fulfilment.return_shipment_item rows; cascade and orphan removal follow the aggregate boundary. */
    @OneToMany(mappedBy = "returnShipment", cascade = CascadeType.ALL, orphanRemoval = true)
    @Setter(AccessLevel.NONE)
    private Set<ReturnShipmentItem> items = new LinkedHashSet<>();

    public void addReturnShipmentItem(ReturnShipmentItem child) {
        items.add(child);
        child.setReturnShipment(this);
    }

    public void removeReturnShipmentItem(ReturnShipmentItem child) {
        items.remove(child);
        child.setReturnShipment(null);
    }
}
