package com.townpet.trustsafety;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import org.springframework.lang.Nullable;

@Entity
@Table(name = "trust_report")
class TrustReportEntity {
  @Id private UUID id;

  /** Null when a guest reported. */
  @Nullable private UUID reporterMemberId;

  @Column(nullable = false, length = 30)
  private String targetType;

  @Column(nullable = false)
  private UUID targetId;

  @Column(nullable = false, length = 40)
  private String reason;

  @Column(length = 1000)
  private String detail;

  @Column(nullable = false, length = 20)
  private String status;

  @Column(nullable = false)
  private Instant createdAt;

  @Nullable private UUID reviewedBy;

  @Nullable private Instant reviewedAt;

  protected TrustReportEntity() {}

  TrustReportEntity(
      UUID id, @Nullable UUID reporter, String targetType, UUID targetId, String reason, String detail, Instant now) {
    this.id = id;
    this.reporterMemberId = reporter;
    this.targetType = targetType;
    this.targetId = targetId;
    this.reason = reason;
    this.detail = detail;
    this.status = "OPEN";
    this.createdAt = now;
  }

  @Nullable
  Instant getReviewedAt() {
    return reviewedAt;
  }

  UUID getId() {
    return id;
  }

  @Nullable
  UUID getReporterMemberId() {
    return reporterMemberId;
  }

  String getTargetType() {
    return targetType;
  }

  UUID getTargetId() {
    return targetId;
  }

  String getReason() {
    return reason;
  }

  String getDetail() {
    return detail;
  }

  String getStatus() {
    return status;
  }

  Instant getCreatedAt() {
    return createdAt;
  }

  void review(String next, UUID reviewer, Instant now) {
    status = next;
    reviewedBy = reviewer;
    reviewedAt = now;
  }
}
