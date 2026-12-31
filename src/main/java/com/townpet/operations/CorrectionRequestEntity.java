package com.townpet.operations;

import com.townpet.common.UuidV7;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "correction_request")
public class CorrectionRequestEntity {
  @Id private UUID id;

  /** Null for a guest. */
  @Nullable private UUID memberId;

  @Column(nullable = false, length = 20)
  private String kind;

  @Column(nullable = false, length = 120)
  private String title;

  @Column(nullable = false, length = 2000)
  private String body;

  @Column(nullable = false, length = 20)
  private String status;

  @Column(nullable = false)
  private Instant createdAt;

  @Nullable
  @Column(length = 2000)
  private String answer;

  @Nullable private UUID handledBy;

  @Nullable private Instant handledAt;

  protected CorrectionRequestEntity() {}

  public CorrectionRequestEntity(
      @Nullable UUID memberId, String kind, String title, String body, Instant now) {
    this.id = UuidV7.randomUuid();
    this.memberId = memberId;
    this.kind = kind;
    this.title = title.trim();
    this.body = body.trim();
    this.status = "OPEN";
    this.createdAt = now;
  }

  public UUID getId() {
    return id;
  }

  void handle(String status, @Nullable String answer, UUID moderator, Instant now) {
    this.answer = answer;
    this.status = status;
    this.handledBy = moderator;
    this.handledAt = now;
  }

  public @Nullable String getAnswer() {
    return answer;
  }

  public String getKind() {
    return kind;
  }

  public @Nullable UUID getMemberId() {
    return memberId;
  }

  public String getTitle() {
    return title;
  }

  public String getBody() {
    return body;
  }

  public String getStatus() {
    return status;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }
}
