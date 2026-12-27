package com.bookworm.fulfilment.domain.model;

import com.bookworm.common.model.ActiveStatus;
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
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/** Maps {@code fulfilment.rate_card}. */
@Entity
@Table(name = "rate_card", schema = "fulfilment")
@SQLDelete(sql = "UPDATE fulfilment.rate_card SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class RateCard extends AuditedEntity {

    /** Logical reference (store.store); no database FK. */
    @Column(name = "store_id", nullable = false)
    private UUID storeId;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    /** FK to ref.currency (reference data owned by the catalog module; kept as an id here). */
    @Column(name = "currency_id", nullable = false)
    private UUID currencyId;

    @Column(name = "valid_from", nullable = false)
    private LocalDate validFrom;

    @Column(name = "valid_to")
    private LocalDate validTo;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 15)
    private ActiveStatus status = ActiveStatus.ACTIVE;

    /** Owned fulfilment.rate_rule rows; cascade and orphan removal follow the aggregate boundary. */
    @OneToMany(mappedBy = "rateCard", cascade = CascadeType.ALL, orphanRemoval = true)
    @Setter(AccessLevel.NONE)
    private Set<RateRule> rules = new LinkedHashSet<>();

    public void addRateRule(RateRule child) {
        rules.add(child);
        child.setRateCard(this);
    }

    public void removeRateRule(RateRule child) {
        rules.remove(child);
        child.setRateCard(null);
    }
}
