package com.bookworm.notification.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.notification.domain.model.Notification;
import com.bookworm.notification.domain.model.NotificationStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Soft-deletable persistence for {@code notification.notification}. */
public interface NotificationRepository extends BaseRepository<Notification> {

    /** Notifications in a status, for example pending dispatch. */
    Page<Notification> findByStatus(NotificationStatus status, Pageable pageable);

    /** Index {@code ix_notification_member_history}. */
    Page<Notification> findByMemberId(UUID memberId, Pageable pageable);

    /** Index {@code ix_notification_member_history}. */
    List<Notification> findByMemberId(UUID memberId);

    /** Index {@code ix_notification_pending}. */
    Page<Notification> findByCreatedAtBefore(Instant createdAt, Pageable pageable);

    /** Index {@code ix_notification_pending}. */
    List<Notification> findByCreatedAtBefore(Instant createdAt);

    /** Index {@code ix_notification_related_entity}. */
    Page<Notification> findByRelatedEntityTypeAndRelatedEntityId(String relatedEntityType, UUID relatedEntityId, Pageable pageable);

    /** Index {@code ix_notification_related_entity}. */
    List<Notification> findByRelatedEntityTypeAndRelatedEntityId(String relatedEntityType, UUID relatedEntityId);

    /** Index {@code ix_notification_template_id}. */
    Page<Notification> findByNotificationTemplateId(UUID notificationTemplateId, Pageable pageable);

    /** Index {@code ix_notification_template_id}. */
    List<Notification> findByNotificationTemplateId(UUID notificationTemplateId);
}
