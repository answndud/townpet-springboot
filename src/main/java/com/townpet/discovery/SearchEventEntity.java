package com.townpet.discovery;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import org.springframework.lang.Nullable;

@Entity
@Table(name = "search_event")
class SearchEventEntity {
  @Id private UUID id;

  @Column(nullable = false, length = 64)
  private String queryHash;

  @Nullable
  @Column(length = 80)
  private String queryText;

  @Column(nullable = false, length = 200)
  private String route;

  @Column(nullable = false)
  private Instant createdAt;

  @Nullable private UUID clientEventId;

  protected SearchEventEntity() {}

  SearchEventEntity(
      UUID id,
      String queryHash,
      @Nullable String queryText,
      String route,
      @Nullable UUID clientEventId,
      Instant now) {
    this.id = id;
    this.queryHash = queryHash;
    this.queryText = queryText;
    this.route = route;
    this.createdAt = now;
    this.clientEventId = clientEventId;
  }

  @Nullable
  UUID getClientEventId() {
    return clientEventId;
  }
}
