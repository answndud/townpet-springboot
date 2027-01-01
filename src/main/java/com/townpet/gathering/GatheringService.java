package com.townpet.gathering;

import com.townpet.common.CapacityTakenException;
import com.townpet.common.DomainProblemException;
import com.townpet.common.ItemPage;
import com.townpet.common.PageCursor;
import com.townpet.common.UuidV7;
import com.townpet.member.api.ExampleMembers;
import com.townpet.notification.api.NotificationEvent;
import com.townpet.relationship.api.BlockDirectory;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.*;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Limit;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
class GatheringService {
  // An id that no row has, for a query that needs one.
  private static final UUID NOBODY = new UUID(0, 0);
  private final GatheringRepository gatherings;
  private final GatheringParticipantRepository participants;
  private final ApplicationEventPublisher events;
  private final Clock clock;
  private final ExampleMembers examples;
  private final BlockDirectory blocks;

  GatheringService(
      GatheringRepository gatherings,
      GatheringParticipantRepository participants,
      ApplicationEventPublisher events,
      Clock clock,
      ExampleMembers examples,
      BlockDirectory blocks) {
    this.blocks = blocks;
    this.gatherings = gatherings;
    this.participants = participants;
    this.events = events;
    this.clock = clock;
    this.examples = examples;
  }

  @Transactional(readOnly = true)
  ItemPage<GatheringView> list(
      Set<UUID> blocked, @Nullable UUID neighborhoodId, @Nullable String cursor, int limit) {
    PageCursor.requireLimit(limit, 100);
    Instant now = Instant.now(clock);
    PageCursor from =
        cursor == null || cursor.isBlank()
            ? new PageCursor(now, NOBODY)
            : PageCursor.decode(cursor);
    return ItemPage.of(
            gatherings.findUpcoming(
                GatheringStatus.ACTIVE,
                now,
                from.createdAt(),
                from.id(),
                blocked.isEmpty() ? Set.of(NOBODY) : blocked,
                neighborhoodId == null,
                neighborhoodId == null ? NOBODY : neighborhoodId,
                Limit.of(limit + 1)),
            limit,
            item -> new PageCursor(item.getStartsAt(), item.getId()))
        .convert(this::views);
  }

  private List<GatheringView> views(List<GatheringEntity> found) {
    Map<UUID, Integer> counts = new HashMap<>();
    if (!found.isEmpty()) {
      participants.countByGatheringIdIn(found.stream().map(GatheringEntity::getId).toList())
          .forEach(row -> counts.put(row.getGatheringId(), Math.toIntExact(row.getParticipantCount())));
    }
    return found.stream()
        .map(gathering -> view(gathering, null, counts.getOrDefault(gathering.getId(), 0)))
        .toList();
  }

  @Transactional(readOnly = true)
  GatheringView get(UUID id, @Nullable UUID viewer) {
    return view(
        gatherings
            .findByIdAndHiddenAtIsNull(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND)),
        viewer);
  }

  @Transactional
  GatheringView create(
      UUID host,
      String title,
      String description,
      String location,
      Instant startsAt,
      int capacity,
      @Nullable UUID neighborhoodId) {
    requireFuture(startsAt);
    GatheringEntity gathering =
        new GatheringEntity(
            UuidV7.randomUuid(),
            host,
            title,
            description,
            location,
            startsAt,
            capacity,
            Instant.now(clock));
    gathering.setNeighborhoodId(neighborhoodId);
    return view(gatherings.save(gathering));
  }

  @Transactional
  GatheringView update(
      UUID id,
      UUID member,
      long version,
      String title,
      String description,
      String location,
      Instant startsAt,
      int capacity,
      @Nullable UUID neighborhoodId) {
    GatheringEntity gathering =
        gatherings
            .findForUpdate(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    if (!gathering.getHostMemberId().equals(member))
      throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    Instant now = Instant.now(clock);
    if (gathering.getVersion() != version
        || gathering.getStatus() != GatheringStatus.ACTIVE
        || !gathering.getStartsAt().isAfter(now))
      throw new ResponseStatusException(HttpStatus.CONFLICT, "Gathering cannot be edited");
    requireFuture(startsAt);
    int joined = Math.toIntExact(participants.countByGatheringId(id));
    if (joined > capacity) throw new CapacityTakenException(joined);
    boolean moved =
        !gathering.getStartsAt().equals(startsAt) || !gathering.getLocation().equals(location);
    gathering.edit(title, description, location, startsAt, capacity);
    gathering.setNeighborhoodId(neighborhoodId);
    gatherings.saveAndFlush(gathering);
    if (moved) notifyParticipants(gathering, "모임 일시나 장소가 바뀌었습니다", "참여한 모임의 바뀐 내용을 확인해 주세요.");
    return view(gathering, member);
  }

  private void requireFuture(Instant startsAt) {
    if (!startsAt.isAfter(Instant.now(clock)))
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "startsAt must be in the future");
  }

  private void notifyParticipants(GatheringEntity gathering, String title, String body) {
    for (GatheringParticipantEntity participant :
        participants.findAllByGatheringIdOrderByJoinedAtAsc(gathering.getId())) {
      if (participant.getMemberId().equals(gathering.getHostMemberId())) continue;
      events.publishEvent(
          new NotificationEvent(
              participant.getMemberId(),
              UuidV7.randomUuid(),
              gathering.getHostMemberId(),
              "GATHERING",
              title,
              body,
              "/gatherings/" + gathering.getId()));
    }
  }

  @Transactional
  GatheringView join(UUID id, UUID member) {
    GatheringEntity gathering =
        gatherings
            .findForUpdate(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    if (blocks.isBlocked(member, gathering.getHostMemberId()))
      throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    examples.requireReal(gathering.getHostMemberId());
    if (gathering.getStatus() != GatheringStatus.ACTIVE)
      throw new GatheringClosedException("GATHERING_CANCELLED");
    if (!gathering.getStartsAt().isAfter(Instant.now(clock)))
      throw new GatheringClosedException("GATHERING_STARTED");
    if (participants.findByGatheringIdAndMemberId(id, member).isPresent())
      return view(gathering, member);
    if (participants.wasRemoved(id, member)) throw new RemovedFromGatheringException();
    if (participants.countByGatheringId(id) >= gathering.getCapacity())
      throw new GatheringClosedException("GATHERING_FULL");
    participants.save(
        new GatheringParticipantEntity(UuidV7.randomUuid(), id, member, Instant.now(clock)));
    events.publishEvent(
        new NotificationEvent(
            gathering.getHostMemberId(),
            UuidV7.randomUuid(),
            member,
            "GATHERING",
            "새 참여자가 있습니다",
            "내가 연 모임에 새로운 참여자가 있습니다.",
            "/gatherings/" + id));
    return view(gathering, member);
  }

  /** Only the host sees who is coming. */
  @Transactional(readOnly = true)
  List<UUID> participants(UUID id, UUID member) {
    GatheringEntity gathering =
        gatherings
            .findByIdAndHiddenAtIsNull(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    if (!gathering.getHostMemberId().equals(member))
      throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    return participants.findAllByGatheringIdOrderByJoinedAtAsc(id).stream()
        .map(GatheringParticipantEntity::getMemberId)
        .toList();
  }

  @Transactional
  GatheringView leave(UUID id, UUID member) {
    GatheringEntity gathering =
        gatherings
            .findForUpdate(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    GatheringParticipantEntity participant =
        participants.findByGatheringIdAndMemberId(id, member).orElse(null);
    if (participant == null) return view(gathering, member);
    participants.delete(participant);
    if (!member.equals(gathering.getHostMemberId())
        && gathering.getStatus() == GatheringStatus.ACTIVE
        && gathering.getStartsAt().isAfter(Instant.now(clock))) {
      events.publishEvent(
          new NotificationEvent(
              gathering.getHostMemberId(),
              UuidV7.randomUuid(),
              member,
              "GATHERING",
              "참여자가 모임에서 빠졌습니다",
              "\"" + gathering.getTitle() + "\" 모임에 빈자리가 생겼습니다.",
              "/gatherings/" + id));
    }
    return view(gathering, member);
  }

  @Transactional
  GatheringView removeParticipant(UUID id, UUID host, UUID member) {
    GatheringEntity gathering =
        gatherings
            .findForUpdate(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    if (!gathering.getHostMemberId().equals(host))
      throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    Instant now = Instant.now(clock);
    if (gathering.getStatus() != GatheringStatus.ACTIVE || !gathering.getStartsAt().isAfter(now))
      throw new ResponseStatusException(HttpStatus.CONFLICT, "Gathering is over");
    participants.delete(
        participants
            .findByGatheringIdAndMemberId(id, member)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND)));
    participants.recordRemoval(id, member, Timestamp.from(now));
    events.publishEvent(
        new NotificationEvent(
            member,
            UuidV7.randomUuid(),
            host,
            "GATHERING",
            "모임 참여가 취소되었습니다",
            "모임을 연 사람이 참여를 취소했습니다.",
            "/gatherings/" + id));
    return view(gathering, host);
  }

  @Transactional
  GatheringView cancel(UUID id, UUID member) {
    GatheringEntity gathering =
        gatherings
            .findForUpdate(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    if (!gathering.getHostMemberId().equals(member))
      throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    boolean announced = gathering.getStatus() == GatheringStatus.ACTIVE;
    gathering.cancel();
    if (announced) notifyParticipants(gathering, "모임이 취소되었습니다", "참여한 모임을 연 사람이 모임을 취소했습니다.");
    return view(gathering, member);
  }

  private GatheringView view(GatheringEntity g) {
    return view(g, null);
  }

  private GatheringView view(GatheringEntity g, @Nullable UUID viewer) {
    return view(g, viewer, Math.toIntExact(participants.countByGatheringId(g.getId())));
  }

  private GatheringView view(GatheringEntity g, @Nullable UUID viewer, int count) {
    boolean joined =
        viewer != null && participants.findByGatheringIdAndMemberId(g.getId(), viewer).isPresent();
    return new GatheringView(
        g.getId(),
        g.getHostMemberId(),
        g.getTitle(),
        g.getDescription(),
        g.getLocation(),
        g.getStartsAt(),
        g.getCapacity(),
        count,
        g.getStatus(),
        joined,
        g.getVersion(),
        g.getNeighborhoodId());
  }

  record GatheringView(
      UUID id,
      UUID hostMemberId,
      String title,
      String description,
      String location,
      Instant startsAt,
      int capacity,
      int participantCount,
      GatheringStatus status,
      boolean joined,
      long version,
      @Nullable UUID neighborhoodId) {}
}

/** Nobody can join any more; the code says why. */
final class GatheringClosedException extends DomainProblemException {
  GatheringClosedException(String code) {
    super(HttpStatus.CONFLICT, code);
  }
}

final class RemovedFromGatheringException extends DomainProblemException {
  RemovedFromGatheringException() {
    super(HttpStatus.CONFLICT, "REMOVED_FROM_GATHERING");
  }
}
