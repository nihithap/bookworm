package com.bookworm.catalog.domain.model;

import com.bookworm.common.persistence.AuditedEntity;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** Maps {@code ref.language}. */
@Entity
@Table(name = "language", schema = "ref")
@SQLDelete(sql = "UPDATE ref.language SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class Language extends AuditedEntity {

    @Column(name = "iso_code", nullable = false, length = 8)
    private String isoCode;

    @Column(name = "name", nullable = false, length = 60)
    private String name;
}
