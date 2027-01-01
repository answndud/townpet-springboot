package com.townpet.care;

import com.townpet.common.UuidV7;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "care_application")
class CareApplicationEntity {
  @Id private UUID id;

  @Column(nullable = false)
  private UUID requestId;

  @Column(nullable = false)
  private UUID applicantMemberId;

  @Column(nullable = false, length = 2000)
  private String message;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  private CareApplicationStatus status;

  @Column(nullable = false)
  private Instant createdAt;

  @Column(nullable = false)
  private Instant updatedAt;

  /** Declined because someone else was chosen, not by an answer to this application. */
  @Column(nullable = false)
  private boolean autoDeclined;

  @Version private long version;

  protected CareApplicationEntity() {}

  CareApplicationEntity(UUID requestId, UUID applicantMemberId, String message, Instant now) {
    this.id = UuidV7.randomUuid();
    this.requestId = requestId;
    this.applicantMemberId = applicantMemberId;
    this.message = message.trim();
    this.status = CareApplicationStatus.PENDING;
    this.createdAt = now;
    this.updatedAt = createdAt;
  }

  void changeStatus(CareApplicationStatus next, Instant now) {
    if (status != CareApplicationStatus.PENDING)
      throw new CareStateConflictException("Application is not pending");
    if (next != CareApplicationStatus.ACCEPTED && next != CareApplicationStatus.DECLINED) {
      throw new CareStateConflictException("Invalid application transition");
    }
    status = next;
    updatedAt = now;
  }

  void withdraw(Instant now) {
    if (status != CareApplicationStatus.PENDING)
      throw new CareStateConflictException("Application is not pending");
    status = CareApplicationStatus.WITHDRAWN;
    updatedAt = now;
  }

  /** The caregiver gave up the care that this application was accepted for. */
  void giveUp(Instant now) {
    if (status != CareApplicationStatus.ACCEPTED)
      throw new CareStateConflictException("Application is not accepted");
    status = CareApplicationStatus.WITHDRAWN;
    updatedAt = now;
  }

  /** Waits for an answer again, because whoever was chosen instead cancelled. */
  void waitAgain(Instant now) {
    if (status != CareApplicationStatus.DECLINED || !autoDeclined)
      throw new CareStateConflictException("Application was answered");
    status = CareApplicationStatus.PENDING;
    autoDeclined = false;
    updatedAt = now;
  }

  /** The same row again, because a member has one application for each request. */
  void applyAgain(String newMessage, Instant now) {
    if (status != CareApplicationStatus.WITHDRAWN)
      throw new CareStateConflictException("Already applied");
    status = CareApplicationStatus.PENDING;
    message = newMessage.trim();
    createdAt = now;
    updatedAt = now;
  }

  UUID getId() {
    return id;
  }

  UUID getRequestId() {
    return requestId;
  }

  UUID getApplicantMemberId() {
    return applicantMemberId;
  }

  String getMessage() {
    return message;
  }

  CareApplicationStatus getStatus() {
    return status;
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
