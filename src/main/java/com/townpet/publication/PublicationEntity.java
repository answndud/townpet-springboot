package com.townpet.publication;

import com.townpet.common.UuidV7;
import com.townpet.publication.api.BodyStyle;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;

@Entity
@Table(name = "publication")
class PublicationEntity {
  @Id private UUID id;

  @Nullable @Column private UUID authorMemberId;

  @Nullable private UUID guestAuthorId;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 40)
  private PublicationType type;

  @Nullable
  @Column(length = 40)
  private String animalInterestCode;

  @Column(nullable = false, length = 120)
  private String title;

  @Column(nullable = false, length = 20000)
  private String body;

  @Convert(converter = BodyStyles.ListConverter.class)
  @Column
  private List<BodyStyle> bodyStyles = List.of();

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  private PublicationLifecycle lifecycle;

  @Column(nullable = false)
  private Instant createdAt;

  @Column(nullable = false)
  private Instant updatedAt;

  @Version private long version;

  protected PublicationEntity() {}

  PublicationEntity(UUID authorMemberId, String title, String body, Instant now) {
    this(authorMemberId, PublicationType.FREE_BOARD, null, title, body, now);
  }

  PublicationEntity(
      UUID authorMemberId,
      @Nullable String animalInterestCode,
      String title,
      String body,
      Instant now) {
    this(authorMemberId, PublicationType.FREE_BOARD, animalInterestCode, title, body, now);
  }

  PublicationEntity(
      UUID authorMemberId,
      PublicationType type,
      @Nullable String animalInterestCode,
      String title,
      String body,
      Instant now) {
    this.id = UuidV7.randomUuid();
    this.authorMemberId = authorMemberId;
    this.type = type;
    this.animalInterestCode = animalInterestCode;
    this.title = title;
    this.body = body;
    this.lifecycle = PublicationLifecycle.ACTIVE;
    this.createdAt = now;
    this.updatedAt = createdAt;
  }

  static PublicationEntity forGuest(
      UUID guestAuthorId,
      PublicationType type,
      @Nullable String animalInterestCode,
      String title,
      String body,
      Instant now) {
    PublicationEntity publication = new PublicationEntity();
    publication.id = UuidV7.randomUuid();
    publication.guestAuthorId = guestAuthorId;
    publication.type = type;
    publication.animalInterestCode = animalInterestCode;
    publication.title = title.trim();
    publication.body = body.trim();
    publication.lifecycle = PublicationLifecycle.ACTIVE;
    publication.createdAt = now;
    publication.updatedAt = publication.createdAt;
    return publication;
  }

  UUID getId() {
    return id;
  }

  @Nullable
  UUID getAuthorMemberId() {
    return authorMemberId;
  }

  @Nullable
  UUID getGuestAuthorId() {
    return guestAuthorId;
  }

  PublicationType getType() {
    return type;
  }

  @Nullable
  String getAnimalInterestCode() {
    return animalInterestCode;
  }

  String getTitle() {
    return title;
  }

  String getBody() {
    return body;
  }

  List<BodyStyle> getBodyStyles() {
    return bodyStyles;
  }

  void setBodyStyles(List<BodyStyle> bodyStyles) {
    this.bodyStyles = bodyStyles;
  }

  PublicationLifecycle getLifecycle() {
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

  void edit(
      @Nullable String animalInterestCode,
      String title,
      String body,
      Instant changedAt) {
    edit(type, animalInterestCode, title, body, changedAt);
  }

  void edit(
      PublicationType type,
      @Nullable String animalInterestCode,
      String title,
      String body,
      Instant changedAt) {
    this.type = type;
    this.animalInterestCode = animalInterestCode;
    this.title = title;
    this.body = body;
    this.updatedAt = changedAt;
  }

  void delete(Instant changedAt) {
    this.lifecycle = PublicationLifecycle.DELETED;
    this.updatedAt = changedAt;
  }

  void restore(Instant changedAt) {
    this.lifecycle = PublicationLifecycle.ACTIVE;
    this.updatedAt = changedAt;
  }

  /**
   * A deleted publication stays deleted. Changing {@code updatedAt} still raises its version, so an
   * overlapping {@link #restore} fails instead of missing the moderator's decision.
   */
  void hide(Instant changedAt) {
    if (!isDeleted()) this.lifecycle = PublicationLifecycle.HIDDEN;
    this.updatedAt = changedAt;
  }

  void makeVisible(Instant changedAt) {
    // Only the author may bring back a deleted publication, through restore.
    if (isDeleted()) throw new PublicationStateConflictException();
    this.lifecycle = PublicationLifecycle.ACTIVE;
    this.updatedAt = changedAt;
  }

  boolean isDeleted() {
    return lifecycle == PublicationLifecycle.DELETED;
  }
}
