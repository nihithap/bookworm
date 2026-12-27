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
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.util.LinkedHashSet;
import java.util.Set;

/** Maps {@code fulfilment.shipping_zone}. */
@Entity
@Table(name = "shipping_zone", schema = "fulfilment")
@SQLDelete(sql = "UPDATE fulfilment.shipping_zone SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class ShippingZone extends AuditedEntity {

    @Column(name = "code", nullable = false, length = 30)
    private String code;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    /** Owned fulfilment.zone_postal_area rows; cascade and orphan removal follow the aggregate boundary. */
    @OneToMany(mappedBy = "shippingZone", cascade = CascadeType.ALL, orphanRemoval = true)
    @Setter(AccessLevel.NONE)
    private Set<ZonePostalArea> postalAreas = new LinkedHashSet<>();

    public void addZonePostalArea(ZonePostalArea child) {
        postalAreas.add(child);
        child.setShippingZone(this);
    }

    public void removeZonePostalArea(ZonePostalArea child) {
        postalAreas.remove(child);
        child.setShippingZone(null);
    }
}
