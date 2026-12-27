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

/** Maps {@code ref.currency}. */
@Entity
@Table(name = "currency", schema = "ref")
@SQLDelete(sql = "UPDATE ref.currency SET is_deleted = true WHERE id = ? AND version = ?")
@SQLRestriction("NOT is_deleted")
@Setter
@Getter
@NoArgsConstructor
public class Currency extends AuditedEntity {

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "code", nullable = false, length = 3, columnDefinition = "char(3)")
    private String code;

    @Column(name = "name", nullable = false, length = 60)
    private String name;

    @Column(name = "minor_unit", nullable = false)
    private short minorUnit = (short) 2;
}
