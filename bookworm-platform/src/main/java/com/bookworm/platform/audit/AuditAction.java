package com.bookworm.platform.audit;

/** Allowed values of {@code platform.audit_log.action} (CHECK constraint). */
public enum AuditAction {
    INSERT,
    UPDATE,
    SOFT_DELETE,
    RESTORE
}
