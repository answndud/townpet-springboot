package com.townpet.notification.api;

import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * @param targetPath the page the notification leads to; null for events stored before it existed
 */
public record NotificationEvent(
    UUID recipientMemberId,
    UUID eventId,
    @Nullable UUID actorMemberId,
    String type,
    String title,
    String body,
    @Nullable String targetPath) {}
