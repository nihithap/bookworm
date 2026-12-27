package com.bookworm.fulfilment.domain.model;

import com.bookworm.common.model.ActiveStatus;
import com.bookworm.common.persistence.AuditedEntity;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

/** Maps {@code fulfilment.carrier}. */
@Entity
@Table(name = "carrier", schema = "fulfilment")
@SQLDelete(sql = "UPDATE fulfilment.carrier SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class Carrier extends AuditedEntity {

    @Column(name = "code", nullable = false, length = 30)
    private String code;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "tracking_url_template", length = 300)
    private String trackingUrlTemplate;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 15)
    private ActiveStatus status = ActiveStatus.ACTIVE;
}
