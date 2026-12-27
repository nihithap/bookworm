package com.bookworm.fulfilment.domain.model;

import com.bookworm.common.persistence.AuditedEntity;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.UUID;

/** Maps {@code fulfilment.zone_postal_area}. */
@Entity
@Table(name = "zone_postal_area", schema = "fulfilment")
@SQLDelete(sql = "UPDATE fulfilment.zone_postal_area SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class ZonePostalArea extends AuditedEntity {

    /** FK shipping_zone_id to fulfilment.shipping_zone. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "shipping_zone_id", nullable = false)
    private ShippingZone shippingZone;

    /** FK to ref.postal_area (reference data owned by the catalog module; kept as an id here). */
    @Column(name = "postal_area_id", nullable = false)
    private UUID postalAreaId;
}
