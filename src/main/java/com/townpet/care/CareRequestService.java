package com.townpet.care;

import com.townpet.common.UuidV7;
import com.townpet.notification.api.NotificationEvent;
import java.time.Clock;
import java.time.Instant;
import java.util.*;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class CareRequestService {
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
  List<CareRequestEntity> open() {
    return requests.findTop100ByStatusAndHiddenAtIsNullAndStartsAtAfterOrderByStartsAtAscIdAsc(
        CareRequestStatus.OPEN, Instant.now(clock));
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
      String rewardHint) {
    if (!endsAt.isAfter(startsAt))
      throw new CareInvalidRequestException("endsAt must be after startsAt");
    CareRequestEntity request =
        requests.saveAndFlush(
            new CareRequestEntity(
                memberId,
                title,
                description,
                location,
                startsAt,
                endsAt,
                rewardHint,
                Instant.now(clock)));
    return new CreateResult(request);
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
      @Nullable String rewardHint) {
    CareRequestEntity request =
        requests
            .findForUpdateByIdAndStatusAndHiddenAtIsNull(id, CareRequestStatus.OPEN)
            .orElseThrow(CareNotFoundException::new);
    if (!request.getRequesterMemberId().equals(memberId)) throw new CareAccessDeniedException();
    if (request.getVersion() != version) throw new CareVersionConflictException();
    Instant now = Instant.now(clock);
    if (!endsAt.isAfter(startsAt) || !startsAt.isAfter(now))
      throw new CareInvalidRequestException("The care period must be in the future");
    boolean moved =
        !request.getStartsAt().equals(startsAt)
            || !request.getEndsAt().equals(endsAt)
            || !request.getLocation().equals(location.trim());
    request.edit(title, description, location, startsAt, endsAt, rewardHint, now);
    requests.saveAndFlush(request);
    if (moved) notifyPending(request, "돌봄 일시나 장소가 바뀌었습니다", "지원한 돌봄 요청의 바뀐 내용을 확인해 주세요.");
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
