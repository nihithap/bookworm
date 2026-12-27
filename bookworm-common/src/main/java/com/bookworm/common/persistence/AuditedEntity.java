package com.bookworm.common.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import org.springframework.data.annotation.CreatedBy;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedBy;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/**
 * Base class for every mutable table. Maps the six standard columns of {@code platform.audit_base}.
 *
 * <ul>
 *   <li><b>Auditing:</b> {@code created_*} and {@code updated_*} are filled by Spring Data JPA
 *       auditing ({@link AuditingEntityListener}). It needs {@code @EnableJpaAuditing} and an
 *       {@code AuditorAware<UUID>} bean. That bean must never return empty, because
 *       {@code created_by} and {@code updated_by} are NOT NULL: use the system actor
 *       {@code 00000000-0000-0000-0000-000000000001} for jobs and event listeners.
 *   <li><b>Optimistic locking:</b> {@link #version} is a JPA {@link Version}. The database trigger
 *       {@code platform.fn_audit_on_update()} also sets {@code version = old + 1}. Both produce the
 *       same value, so there is no double increment. Hibernate sends {@code WHERE id = ? AND version = ?}.
 *   <li><b>Soft delete:</b> {@link #deleted} mirrors {@code is_deleted}. Concrete entities declare
 *       {@code @SQLDelete} and {@code @SQLRestriction("NOT is_deleted")}, so {@code repository.delete(e)}
 *       soft-deletes and queries never see deleted rows. The flag has no setter on purpose.
 * </ul>
 */
@MappedSuperclass
@EntityListeners(AuditingEntityListener.class)
@Getter
public abstract class AuditedEntity extends BaseEntity {

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @CreatedBy
    @Column(name = "created_by", nullable = false, updatable = false)
    private UUID createdBy;

    @LastModifiedDate
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @LastModifiedBy
    @Column(name = "updated_by", nullable = false)
    private UUID updatedBy;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Column(name = "is_deleted", nullable = false)
    private boolean deleted;
}
