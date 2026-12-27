package com.bookworm.platform.audit;

import com.bookworm.common.persistence.AppendOnlyRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.UUID;

/** Append-only (insert and read) persistence for {@code platform.audit_log}. */
public interface AuditLogRepository extends AppendOnlyRepository<AuditLog> {

    /** Index {@code ix_audit_log_actor}. */
    Page<AuditLog> findByCreatedBy(UUID createdBy, Pageable pageable);

    /** Index {@code ix_audit_log_entity}. */
    Page<AuditLog> findBySchemaNameAndTableNameAndEntityId(String schemaName, String tableName, UUID entityId, Pageable pageable);
}
