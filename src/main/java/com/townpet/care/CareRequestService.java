package com.townpet.care;

import com.townpet.common.ItemPage;
import com.townpet.common.PageCursor;
import com.townpet.common.UuidV7;
import com.townpet.notification.api.NotificationEvent;
import java.time.Clock;
import java.time.Instant;
import java.util.*;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class CareRequestService {
  // An id that no row has, for a query that needs one.
  private static final UUID NOBODY = new UUID(0, 0);
  private final CareRequestRepository requests;
  private final CareApplicationRepository applications;
  private final ApplicationEventPublisher events;
  private final Clock clock;

  CareRequestService(
      CareRequestRepository requests,
      CareApplicationRepository applications,
      ApplicationEventPublisher events,
      Clock clock) {
    this.applications = applications;
    this.events = events;
    this.requests = requests;
    this.clock = clock;
  }

  @Transactional(readOnly = true)
  ItemPage<CareRequestEntity> open(
      Set<UUID> blocked, @Nullable UUID neighborhoodId, @Nullable String cursor, int limit) {
    PageCursor.requireLimit(limit, 100);
    Instant now = Instant.now(clock);
    PageCursor from =
        cursor == null || cursor.isBlank()
            ? new PageCursor(now, NOBODY)
            : PageCursor.decode(cursor);
    return ItemPage.of(
        requests.findUpcoming(
            CareRequestStatus.OPEN,
            now,
            from.createdAt(),
            from.id(),
            blocked.isEmpty() ? Set.of(NOBODY) : blocked,
            neighborhoodId == null,
            neighborhoodId == null ? NOBODY : neighborhoodId,
            Limit.of(limit + 1)),
        limit,
        item -> new PageCursor(item.getStartsAt(), item.getId()));
  }

  @Transactional(readOnly = true)
  Optional<CareRequestEntity> get(UUID id) {
    return requests.findByIdAndHiddenAtIsNull(id);
  }

  @Transactional
  CreateResult create(
      UUID memberId,
      String title,
      String description,
      String location,
      Instant startsAt,
      Instant endsAt,
      String rewardHint,
      @Nullable UUID neighborhoodId) {
    requireFuture(startsAt, endsAt);
    CareRequestEntity request =
        new CareRequestEntity(
            memberId,
            title,
            description,
            location,
            startsAt,
            endsAt,
            rewardHint,
            Instant.now(clock));
    request.setNeighborhoodId(neighborhoodId);
    return new CreateResult(requests.saveAndFlush(request));
  }

  /** Only while the request is open: once matched, the caregiver has agreed to these terms. */
  @Transactional
  void update(
      UUID memberId,
      UUID id,
      long version,
      String title,
      String description,
      String location,
      Instant startsAt,
      Instant endsAt,
      @Nullable String rewardHint,
      @Nullable UUID neighborhoodId) {
    CareRequestEntity request =
        requests
            .findForUpdateByIdAndStatusAndHiddenAtIsNull(id, CareRequestStatus.OPEN)
            .orElseThrow(CareNotFoundException::new);
    if (!request.getRequesterMemberId().equals(memberId)) throw new CareAccessDeniedException();
    if (request.getVersion() != version) throw new CareVersionConflictException();
    Instant now = Instant.now(clock);
    requireFuture(startsAt, endsAt);
    boolean moved =
        !request.getStartsAt().equals(startsAt)
            || !request.getEndsAt().equals(endsAt)
            || !request.getLocation().equals(location.trim());
    request.edit(title, description, location, startsAt, endsAt, rewardHint, now);
    request.setNeighborhoodId(neighborhoodId);
    requests.saveAndFlush(request);
    if (moved) notifyPending(request, "돌봄 일시나 장소가 바뀌었습니다", "지원한 돌봄 요청의 바뀐 내용을 확인해 주세요.");
  }

  private void requireFuture(Instant startsAt, Instant endsAt) {
    if (!endsAt.isAfter(startsAt) || !startsAt.isAfter(Instant.now(clock)))
      throw new CareInvalidRequestException("The care period must be in the future");
  }

  private void notifyPending(CareRequestEntity request, String title, String body) {
    for (CareApplicationEntity application :
        applications.findAllByRequestIdAndStatus(request.getId(), CareApplicationStatus.PENDING)) {
      events.publishEvent(
          new NotificationEvent(
              application.getApplicantMemberId(),
              UuidV7.randomUuid(),
              request.getRequesterMemberId(),
              "CARE",
              title,
              body,
              "/care/" + request.getId()));
    }
  }

  @Transactional
  void cancel(UUID memberId, UUID id, long version) {
    CareRequestEntity request =
        requests
            .findForUpdateByIdAndStatusAndHiddenAtIsNull(id, CareRequestStatus.OPEN)
            .orElseThrow(CareNotFoundException::new);
    if (!request.getRequesterMemberId().equals(memberId)) throw new CareAccessDeniedException();
    if (request.getVersion() != version) throw new CareVersionConflictException();
    request.cancel(Instant.now(clock));
    requests.saveAndFlush(request);
    notifyPending(request, "지원한 돌봄 요청이 취소되었습니다", "요청한 사람이 돌봄 요청을 취소했습니다.");
  }

  record CreateResult(CareRequestEntity request) {}
}
