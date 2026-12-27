package com.bookworm.platform.audit;

import com.bookworm.common.persistence.AppendOnlyEntity;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.util.Map;
import java.util.UUID;

/** Maps {@code platform.audit_log}. */
@Entity
@Table(name = "audit_log", schema = "platform")
@Immutable
@Setter
@Getter
@NoArgsConstructor
public class AuditLog extends AppendOnlyEntity {

    @Column(name = "schema_name", nullable = false, length = 40)
    private String schemaName;

    @Column(name = "table_name", nullable = false, length = 60)
    private String tableName;

    @Column(name = "entity_id", nullable = false)
    private UUID entityId;

    @Enumerated(EnumType.STRING)
    @Column(name = "action", nullable = false, length = 12)
    private AuditAction action;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "changed_values", columnDefinition = "jsonb")
    private Map<String, Object> changedValues;
}
