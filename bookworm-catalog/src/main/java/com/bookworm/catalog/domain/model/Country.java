package com.bookworm.catalog.domain.model;

import com.bookworm.common.persistence.AuditedEntity;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.type.SqlTypes;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** Maps {@code ref.country}. */
@Entity
@Table(name = "country", schema = "ref")
@SQLDelete(sql = "UPDATE ref.country SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class Country extends AuditedEntity {

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "iso2", nullable = false, length = 2, columnDefinition = "char(2)")
    private String iso2;

    @Column(name = "name", nullable = false, length = 100)
    private String name;
}
