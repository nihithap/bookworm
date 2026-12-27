package com.bookworm.fulfilment.domain.model;

import com.bookworm.common.persistence.AppendOnlyEntity;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Immutable;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;

/** Maps {@code fulfilment.tracking_event}. */
@Entity
@Table(name = "tracking_event", schema = "fulfilment")
@Immutable
@Setter
@Getter
@NoArgsConstructor
public class TrackingEvent extends AppendOnlyEntity {

    /** FK shipment_id to fulfilment.shipment. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "shipment_id", nullable = false)
    private Shipment shipment;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private ShipmentStatus status;

    @Column(name = "location", length = 150)
    private String location;

    @Column(name = "carrier_status_code", length = 40)
    private String carrierStatusCode;

    @Column(name = "description", length = 300)
    private String description;

    /** carrier time */
    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;
}
