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

/** Maps {@code fulfilment.shipment_item}. */
@Entity
@Table(name = "shipment_item", schema = "fulfilment")
@SQLDelete(sql = "UPDATE fulfilment.shipment_item SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class ShipmentItem extends AuditedEntity {

    /** FK shipment_id to fulfilment.shipment. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "shipment_id", nullable = false)
    private Shipment shipment;

    /** Logical reference (ordering.order_line); no database FK. */
    @Column(name = "order_line_id", nullable = false)
    private UUID orderLineId;

    @Column(name = "quantity", nullable = false)
    private int quantity;
}
