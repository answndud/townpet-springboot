package com.townpet.engagement;

import com.townpet.common.UuidV7;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.springframework.lang.Nullable;

@Entity
@Table(name = "engagement_comment")
class CommentEntity {
  @Id private UUID id;

  @Nullable private UUID publicationId;

  @Nullable
  @Column(length = 20)
  private String contentKind;

  @Nullable private UUID contentId;

  @Nullable @Column private UUID authorMemberId;

  @Nullable private UUID guestAuthorId;

  @Nullable private UUID parentCommentId;

  @Column(nullable = false, length = 5000)
  private String body;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  private CommentLifecycle lifecycle;

  @Column(nullable = false)
  private Instant createdAt;

  @Column(nullable = false)
  private Instant updatedAt;

  @Version private long version;


  protected CommentEntity() {}

  CommentEntity(
      CommentTarget target, UUID authorMemberId, @Nullable UUID parentCommentId, String body, Instant now) {
    this.id = UuidV7.randomUuid();
    placeUnder(target);
    this.authorMemberId = authorMemberId;
    this.parentCommentId = parentCommentId;
    this.body = body;
    this.lifecycle = CommentLifecycle.ACTIVE;
    this.createdAt = now;
    this.updatedAt = createdAt;
  }

  static CommentEntity forGuest(
      CommentTarget target, UUID guestAuthorId, @Nullable UUID parentCommentId, String body, Instant now) {
    CommentEntity comment = new CommentEntity();
    comment.id = UuidV7.randomUuid();
    comment.placeUnder(target);
    comment.guestAuthorId = guestAuthorId;
    comment.parentCommentId = parentCommentId;
    comment.body = body.trim();
    comment.lifecycle = CommentLifecycle.ACTIVE;
    comment.createdAt = now;
    comment.updatedAt = comment.createdAt;
    return comment;
  }

  private void placeUnder(CommentTarget target) {
    if (target.kind() == null) {
      this.publicationId = target.id();
    } else {
      this.contentKind = target.kind();
      this.contentId = target.id();
    }
  }

  void delete(Instant changedAt) {
    this.lifecycle = CommentLifecycle.DELETED;
    this.updatedAt = changedAt;
  }

  void deleteByModerator(Instant changedAt) {
    this.lifecycle = CommentLifecycle.MODERATOR_DELETED;
    this.updatedAt = changedAt;
  }

  void restoreByModerator(Instant changedAt) {
    this.lifecycle = CommentLifecycle.ACTIVE;
    this.updatedAt = changedAt;
  }

  void edit(String nextBody, Instant changedAt) {
    this.body = nextBody.trim();
    this.updatedAt = changedAt;
  }

  UUID getId() {
    return id;
  }

  /** Null for a comment on something other than a publication. */
  @Nullable
  UUID getPublicationId() {
    return publicationId;
  }

  CommentTarget getTarget() {
    return publicationId == null
        ? new CommentTarget(contentKind, Objects.requireNonNull(contentId))
        : CommentTarget.publication(publicationId);
  }

  @Nullable
  UUID getAuthorMemberId() {
    return authorMemberId;
  }

  /** Guest comments have no member author, so they are never authored by a member. */
  boolean isAuthoredByMember(UUID memberId) {
    return memberId.equals(authorMemberId);
  }

  @Nullable
  UUID getGuestAuthorId() {
    return guestAuthorId;
  }

  @Nullable
  UUID getParentCommentId() {
    return parentCommentId;
  }

  String getBody() {
    return body;
  }

  CommentLifecycle getLifecycle() {
    return lifecycle;
  }

  Instant getCreatedAt() {
    return createdAt;
  }

  Instant getUpdatedAt() {
    return updatedAt;
  }

  long getVersion() {
    return version;
  }

}
