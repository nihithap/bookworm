package com.bookworm.common.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.MappedSuperclass;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import org.springframework.data.annotation.CreatedBy;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/**
 * Base class for insert-only ledger and history tables ({@code platform.audit_base_append}).
 *
 * <p>These tables carry only {@code id}, {@code created_at} and {@code created_by}. The database
 * rejects every UPDATE through {@code platform.fn_block_update()}, so concrete entities are also
 * marked {@code @Immutable}. They have no version column and no soft delete.
 */
@MappedSuperclass
@EntityListeners(AuditingEntityListener.class)
@Getter
public abstract class AppendOnlyEntity extends BaseEntity {

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @CreatedBy
    @Column(name = "created_by", nullable = false, updatable = false)
    private UUID createdBy;
}
