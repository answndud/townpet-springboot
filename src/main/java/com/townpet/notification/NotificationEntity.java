package com.townpet.notification;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import org.springframework.lang.Nullable;

@Entity
@Table(name = "notification")
class NotificationEntity {
  @Id private UUID id;

  @Column(nullable = false)
  private UUID recipientMemberId;

  @Column(nullable = false, unique = true)
  private UUID eventId;

  @Column(nullable = false, length = 40)
  private String type;

  @Column(nullable = false, length = 160)
  private String title;

  @Column(nullable = false, length = 1000)
  private String body;

  @Nullable
  @Column(length = 200)
  private String targetPath;

  @Nullable private Instant readAt;

  @Column(nullable = false)
  private Instant createdAt;

  protected NotificationEntity() {}

  NotificationEntity(UUID id, UUID eventId, UUID recipientMemberId, String type, String title, String body, Instant now) {
    this.id = id;
    this.eventId = eventId;
    this.recipientMemberId = recipientMemberId;
    this.type = type;
    this.title = title;
    this.body = body;
    this.createdAt = now;
  }

  UUID getId() {
    return id;
  }

  UUID getRecipientMemberId() {
    return recipientMemberId;
  }

  String getType() {
    return type;
  }

  String getTitle() {
    return title;
  }

  String getBody() {
    return body;
  }

  @Nullable
  String getTargetPath() {
    return targetPath;
  }

  @Nullable
  Instant getReadAt() {
    return readAt;
  }

  Instant getCreatedAt() {
    return createdAt;
  }

  void markRead(Instant now) {
    readAt = now;
  }
}
