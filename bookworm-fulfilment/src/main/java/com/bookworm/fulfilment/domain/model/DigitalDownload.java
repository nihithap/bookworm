package com.bookworm.fulfilment.domain.model;

import com.bookworm.common.persistence.AppendOnlyEntity;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.net.InetAddress;

/** Maps {@code fulfilment.digital_download}. */
@Entity
@Table(name = "digital_download", schema = "fulfilment")
@Immutable
@Setter
@Getter
@NoArgsConstructor
public class DigitalDownload extends AppendOnlyEntity {

    /** FK digital_entitlement_id to fulfilment.digital_entitlement. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "digital_entitlement_id", nullable = false)
    private DigitalEntitlement digitalEntitlement;

    @JdbcTypeCode(SqlTypes.INET)
    @Column(name = "ip_address", columnDefinition = "inet")
    private InetAddress ipAddress;
}
