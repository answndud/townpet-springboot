package com.townpet.care;

import com.townpet.common.UuidV7;
import com.townpet.member.api.ExampleMembers;
import com.townpet.notification.api.NotificationEvent;
import com.townpet.relationship.api.BlockDirectory;
import java.time.Clock;
import java.time.Instant;
import java.util.*;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class CareApplicationService {
  private final CareRequestRepository requests;
  private final Clock clock;
  private final CareApplicationRepository applications;
  private final ApplicationEventPublisher events;
  private final ExampleMembers examples;
  private final BlockDirectory blocks;

  CareApplicationService(CareRequestRepository requests, CareApplicationRepository applications,
      ApplicationEventPublisher events, Clock clock, ExampleMembers examples,
      BlockDirectory blocks) {
    this.blocks = blocks;
    this.requests = requests;
    this.applications = applications;
    this.events = events;
    this.clock = clock;
    this.examples = examples;
  }

  @Transactional
  CareApplicationEntity apply(UUID applicant, UUID requestId, String message) {
    CareRequestEntity request =
        requests
            .findByIdAndStatusAndHiddenAtIsNull(requestId, CareRequestStatus.OPEN)
            .orElseThrow(CareNotFoundException::new);
    if (blocks.isBlocked(applicant, request.getRequesterMemberId()))
      throw new CareNotFoundException();
    examples.requireReal(request.getRequesterMemberId());
    if (!request.getStartsAt().isAfter(Instant.now(clock)))
      throw new CareStateConflictException("Request has expired");
    if (request.getRequesterMemberId().equals(applicant))
      throw new CareInvalidRequestException("Requester cannot apply");
    Instant now = Instant.now(clock);
    CareApplicationEntity earlier =
        applications.findByRequestIdAndApplicantMemberId(requestId, applicant).orElse(null);
    if (earlier != null) earlier.applyAgain(message, now);
    try {
      CareApplicationEntity application =
          applications.saveAndFlush(
              earlier != null
                  ? earlier
                  : new CareApplicationEntity(requestId, applicant, message, now));
      events.publishEvent(
          new NotificationEvent(
              request.getRequesterMemberId(),
              UuidV7.randomUuid(),
              applicant,
              "CARE",
              "돌봄 지원이 도착했습니다",
              "돌봄 요청에 새로운 지원자가 있습니다.",
              "/care/" + requestId));
      return application;
    } catch (DataIntegrityViolationException e) {
      throw new CareStateConflictException("Already applied", e);
    }
  }

  @Transactional(readOnly = true)
  Optional<CareApplicationEntity> ownApplication(UUID applicant, UUID requestId) {
    if (requests.findByIdAndHiddenAtIsNull(requestId).isEmpty()) throw new CareNotFoundException();
    return applications.findByRequestIdAndApplicantMemberId(requestId, applicant);
  }

  /** Only until the requester has answered; the lock keeps an acceptance from crossing it. */
  @Transactional
  void withdraw(UUID applicant, UUID requestId) {
    if (requests
        .findForUpdateByIdAndStatusAndHiddenAtIsNull(requestId, CareRequestStatus.OPEN)
        .isEmpty()) throw new CareNotFoundException();
    applications
        .findByRequestIdAndApplicantMemberId(requestId, applicant)
        .orElseThrow(CareNotFoundException::new)
        .withdraw(Instant.now(clock));
  }

  @Transactional(readOnly = true)
  List<CareApplicationEntity> listForRequester(UUID requester, UUID requestId) {
    CareRequestEntity request =
        requests.findByIdAndHiddenAtIsNull(requestId).orElseThrow(CareNotFoundException::new);
    if (!request.getRequesterMemberId().equals(requester)) throw new CareAccessDeniedException();
    return applications.findTop100ByRequestIdOrderByCreatedAtAscIdAsc(requestId);
  }

  @Transactional
  CareApplicationEntity decide(
      UUID requester,
      UUID requestId,
      UUID applicationId,
      CareApplicationStatus status,
      long version) {
    CareRequestEntity request =
        requests.findByIdAndHiddenAtIsNull(requestId).orElseThrow(CareNotFoundException::new);
    if (!request.getRequesterMemberId().equals(requester)) throw new CareAccessDeniedException();
    if (request.getStatus() != CareRequestStatus.OPEN) {
      throw new CareStateConflictException("Request is no longer open");
    }
    if (!request.getStartsAt().isAfter(Instant.now(clock))) {
      throw new CareStateConflictException("Request has expired");
    }
    // Accepting also creates the assignment, so it only goes through CareAssignmentService.accept.
    if (status != CareApplicationStatus.DECLINED) {
      throw new CareStateConflictException("Only DECLINED is allowed");
    }
    CareApplicationEntity application =
        applications
            .findByIdAndRequestId(applicationId, requestId)
            .orElseThrow(CareNotFoundException::new);
    if (application.getVersion() != version) throw new CareVersionConflictException();
    application.changeStatus(status, Instant.now(clock));
    events.publishEvent(declined(application, requester));
    return applications.saveAndFlush(application);
  }

  static NotificationEvent declined(CareApplicationEntity application, UUID requester) {
    return new NotificationEvent(
        application.getApplicantMemberId(),
        UuidV7.randomUuid(),
        requester,
        "CARE",
        "돌봄 지원이 거절되었습니다",
        "지원한 돌봄 요청에서 다른 분을 찾기로 했습니다.",
        "/care/" + application.getRequestId());
  }
}
