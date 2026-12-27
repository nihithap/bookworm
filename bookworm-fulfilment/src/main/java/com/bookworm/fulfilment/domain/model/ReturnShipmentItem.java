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

/** Maps {@code fulfilment.return_shipment_item}. */
@Entity
@Table(name = "return_shipment_item", schema = "fulfilment")
@SQLDelete(sql = "UPDATE fulfilment.return_shipment_item SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class ReturnShipmentItem extends AuditedEntity {

    /** FK return_shipment_id to fulfilment.return_shipment. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "return_shipment_id", nullable = false)
    private ReturnShipment returnShipment;

    /** Logical reference (ordering.return_line); no database FK. */
    @Column(name = "return_line_id", nullable = false)
    private UUID returnLineId;

    @Column(name = "quantity", nullable = false)
    private int quantity;
}
