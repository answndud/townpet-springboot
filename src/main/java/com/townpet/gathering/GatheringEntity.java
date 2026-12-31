package com.townpet.gathering;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import org.springframework.lang.Nullable;

@Entity
@Table(name = "gathering")
class GatheringEntity {
  @Id private UUID id;

  @Column(nullable = false)
  private UUID hostMemberId;

  @Column(nullable = false, length = 160)
  private String title;

  @Column(nullable = false, length = 5000)
  private String description;

  @Column(nullable = false, length = 200)
  private String location;

  @Column(nullable = false)
  private Instant startsAt;

  @Column(nullable = false)
  private int capacity;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  private GatheringStatus status;

  @Column(nullable = false)
  private Instant createdAt;

  @Nullable private UUID neighborhoodId;

  // Written only by a moderator's direct update, so saving this entity cannot bring the post back.
  @Nullable
  @Column(insertable = false, updatable = false)
  private Instant hiddenAt;

  @Version private long version;

  protected GatheringEntity() {}

  /** Creates a gathering stamped with the current time; prefer the overload taking the time. */
  GatheringEntity(
      UUID id,
      UUID hostMemberId,
      String title,
      String description,
      String location,
      Instant startsAt,
      int capacity) {
    this(id, hostMemberId, title, description, location, startsAt, capacity, Instant.now());
  }

  GatheringEntity(
      UUID id,
      UUID hostMemberId,
      String title,
      String description,
      String location,
      Instant startsAt,
      int capacity,
      Instant now) {
    this.id = id;
    this.hostMemberId = hostMemberId;
    this.title = title;
    this.description = description;
    this.location = location;
    this.startsAt = startsAt;
    this.capacity = capacity;
    this.status = GatheringStatus.ACTIVE;
    this.createdAt = now;
  }

  UUID getId() {
    return id;
  }

  UUID getHostMemberId() {
    return hostMemberId;
  }

  String getTitle() {
    return title;
  }

  String getDescription() {
    return description;
  }

  String getLocation() {
    return location;
  }

  Instant getStartsAt() {
    return startsAt;
  }

  int getCapacity() {
    return capacity;
  }

  GatheringStatus getStatus() {
    return status;
  }

  @Nullable
  UUID getNeighborhoodId() {
    return neighborhoodId;
  }

  void setNeighborhoodId(@Nullable UUID neighborhoodId) {
    this.neighborhoodId = neighborhoodId;
  }

  long getVersion() {
    return version;
  }

  void edit(
      String title, String description, String location, Instant startsAt, int capacity) {
    this.title = title;
    this.description = description;
    this.location = location;
    this.startsAt = startsAt;
    this.capacity = capacity;
  }

  void cancel() {
    status = GatheringStatus.CANCELLED;
  }
}
