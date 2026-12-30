package com.townpet.operations;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import org.springframework.lang.Nullable;

@Entity
@Table(name = "acquisition_event")
class AcquisitionEventEntity {
  @Id private UUID id;

  @Column(nullable = false, length = 80)
  private String eventName;

  @Column(nullable = false, length = 200)
  private String route;

  @Nullable
  @Column(length = 64)
  private String anonymousKeyHash;

  /** Host name of the site the visit came from; null when it came directly. */
  @Nullable
  @Column(length = 120)
  private String referrerHost;

  @Column(nullable = false)
  private Instant createdAt;

  @Nullable private UUID clientEventId;

  protected AcquisitionEventEntity() {}

  AcquisitionEventEntity(
      UUID id,
      String eventName,
      String route,
      @Nullable String anonymousKeyHash,
      @Nullable String referrerHost,
      @Nullable UUID clientEventId, Instant now) {
    this.id = id;
    this.eventName = eventName;
    this.route = route;
    this.anonymousKeyHash = anonymousKeyHash;
    this.referrerHost = referrerHost;
    this.createdAt = now;
    this.clientEventId = clientEventId;
  }

  @Nullable
  UUID getClientEventId() {
    return clientEventId;
  }
}
