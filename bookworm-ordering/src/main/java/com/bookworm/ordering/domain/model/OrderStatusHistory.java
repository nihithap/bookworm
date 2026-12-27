package com.bookworm.ordering.domain.model;

import com.bookworm.common.persistence.AppendOnlyEntity;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Immutable;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Maps {@code ordering.order_status_history}. */
@Entity
@Table(name = "order_status_history", schema = "ordering")
@Immutable
@Setter
@Getter
@NoArgsConstructor
public class OrderStatusHistory extends AppendOnlyEntity {

    /** FK order_id to ordering.customer_order. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false)
    private CustomerOrder customerOrder;

    @Column(name = "from_status", length = 20)
    private String fromStatus;

    @Column(name = "to_status", nullable = false, length = 20)
    private String toStatus;

    @Column(name = "reason", length = 300)
    private String reason;
}
