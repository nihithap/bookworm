package com.bookworm.api.model;

import jakarta.validation.constraints.NotNull;

import java.time.Instant;

/**
 * @param fromStatus May be {@code null}.
 * @param reason May be {@code null}.
 */
public record OrderTimelineEvent(
        OrderStatus fromStatus,
        @NotNull OrderStatus toStatus,
        String reason,
        @NotNull Instant occurredAt,
        @NotNull ActorType actorType
) {

    public enum ActorType {
        MEMBER,
        SUPPORT,
        SYSTEM
    }
}
