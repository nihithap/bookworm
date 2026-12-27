package com.bookworm.common.persistence;

import com.bookworm.common.error.DomainException;
import com.bookworm.common.error.ErrorCode;
import java.util.Objects;

/** Optimistic-lock pre-check for the {@code If-Match} header (passed in as {@code expectedVersion}). */
public final class Versions {

    private Versions() {
    }

    /**
     * @throws DomainException {@code PRECONDITION_REQUIRED} when no version was sent,
     *                         {@code VERSION_CONFLICT} when it differs from the loaded row
     */
    public static void check(AuditedEntity entity, Long expected) {
        if (expected == null) {
            throw new DomainException(ErrorCode.PRECONDITION_REQUIRED);
        }
        if (!Objects.equals(entity.getVersion(), expected)) {
            throw DomainException.of(ErrorCode.VERSION_CONFLICT, "currentVersion", entity.getVersion());
        }
    }
}
