package com.bookworm.notification.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.notification.domain.model.NotificationChannel;
import com.bookworm.notification.domain.model.NotificationTemplate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code notification.notification_template}. */
public interface NotificationTemplateRepository extends BaseRepository<NotificationTemplate> {

    /** Unique lookup, index {@code uq_notification_template}. */
    Optional<NotificationTemplate> findByCodeAndChannelAndLanguageId(String code, NotificationChannel channel, UUID languageId);

    /** Unique lookup, index {@code uq_notification_template}. */
    boolean existsByCodeAndChannelAndLanguageId(String code, NotificationChannel channel, UUID languageId);

    /** Index {@code ix_notification_template_language_id}. */
    Page<NotificationTemplate> findByLanguageId(UUID languageId, Pageable pageable);

    /** Index {@code ix_notification_template_language_id}. */
    List<NotificationTemplate> findByLanguageId(UUID languageId);
}
