package com.bookworm.ordering.domain.model;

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
import java.util.LinkedHashSet;
import java.util.Set;

/** Maps {@code ordering.return_request}. */
@Entity
@Table(name = "return_request", schema = "ordering")
@SQLDelete(sql = "UPDATE ordering.return_request SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class ReturnRequest extends AuditedEntity {

    /** FK order_id to ordering.customer_order. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false)
    private CustomerOrder customerOrder;

    @Column(name = "request_number", nullable = false, length = 30)
    private String requestNumber;

    /** FK reason_id to ordering.return_reason. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "reason_id", nullable = false)
    private ReturnReason reason;

    @Column(name = "comment", length = 1000)
    private String comment;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private ReturnStatus status = ReturnStatus.REQUESTED;

    /** Owned ordering.return_line rows; cascade and orphan removal follow the aggregate boundary. */
    @OneToMany(mappedBy = "returnRequest", cascade = CascadeType.ALL, orphanRemoval = true)
    @Setter(AccessLevel.NONE)
    private Set<ReturnLine> lines = new LinkedHashSet<>();

    public void addReturnLine(ReturnLine child) {
        lines.add(child);
        child.setReturnRequest(this);
    }

    public void removeReturnLine(ReturnLine child) {
        lines.remove(child);
        child.setReturnRequest(null);
    }
}
