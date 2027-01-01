package com.townpet.care;

import com.townpet.common.UuidV7;
import com.townpet.notification.api.NotificationEvent;
import com.townpet.relationship.api.BlockDirectory;
import java.time.Clock;
import java.time.Instant;
import java.util.*;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class CareAssignmentService {
  private final CareRequestRepository requests;
  private final CareApplicationRepository applications;
  private final CareAssignmentRepository assignments;
  private final Clock clock;
  private final CareFeedbackRepository feedbacks;
  private final ApplicationEventPublisher events;
  private final BlockDirectory blocks;

  CareAssignmentService(
      CareRequestRepository r,
      CareApplicationRepository a,
      CareAssignmentRepository s,
      CareFeedbackRepository f,
      ApplicationEventPublisher events,
      Clock clock,
      BlockDirectory blocks) {
    this.blocks = blocks;
    requests = r;
    applications = a;
    assignments = s;
    feedbacks = f;
    this.events = events;
    this.clock = clock;
  }

  @Transactional
  CareAssignmentEntity findForParticipant(UUID actor, UUID requestId) {
    CareAssignmentEntity assignment =
        assignments
            .findFirstByRequestIdOrderByCreatedAtDescIdDesc(requestId)
            .orElseThrow(CareNotFoundException::new);
    CareRequestEntity request =
        requests.findByIdAndHiddenAtIsNull(requestId).orElseThrow(CareNotFoundException::new);
    if (!request.getRequesterMemberId().equals(actor)
        && !assignment.getCaregiverMemberId().equals(actor)) throw new CareAccessDeniedException();
    return assignment;
  }

  @Transactional
  CareAssignmentEntity accept(UUID requester, UUID requestId, UUID applicationId, long appVersion) {
    CareRequestEntity request =
        requests
            .findForUpdateByIdAndStatusAndHiddenAtIsNull(requestId, CareRequestStatus.OPEN)
            .orElseThrow(CareNotFoundException::new);
    if (!request.getRequesterMemberId().equals(requester)) throw new CareAccessDeniedException();
    if (assignments.existsByRequestIdAndStatusNot(
        requestId, CareAssignmentStatus.CANCELLED_BY_CAREGIVER))
      throw new CareStateConflictException("Assignment already exists");
    CareApplicationEntity application =
        applications
            .findByIdAndRequestId(applicationId, requestId)
            .orElseThrow(CareNotFoundException::new);
    if (application.getVersion() != appVersion) throw new CareVersionConflictException();
    // Either may have changed since the application.
    if (blocks.isBlocked(requester, application.getApplicantMemberId()))
      throw new CareNotFoundException();
    if (!request.getStartsAt().isAfter(Instant.now(clock)))
      throw new CareStateConflictException("Request has expired");
    application.changeStatus(CareApplicationStatus.ACCEPTED, Instant.now(clock));
    applications.save(application);
    for (CareApplicationEntity other :
        applications.findAllByRequestIdAndStatus(requestId, CareApplicationStatus.PENDING)) {
      events.publishEvent(CareApplicationService.declined(other, requester));
    }
    applications.declineOtherPending(requestId, application.getId(), Instant.now(clock));
    CareAssignmentEntity assignment =
        assignments.save(new CareAssignmentEntity(
                requestId, application.getApplicantMemberId(), Instant.now(clock)));
    request.markMatched(Instant.now(clock));
    requests.save(request);
    events.publishEvent(
        new NotificationEvent(
            application.getApplicantMemberId(),
            UuidV7.randomUuid(),
            requester,
            "CARE",
            "돌봄 지원이 수락되었습니다",
            "지원한 돌봄 요청의 돌보미로 정해졌습니다.",
            "/care/" + requestId));
    return assignments.saveAndFlush(assignment);
  }

  @Transactional
  CareAssignmentEntity transition(UUID actor, UUID id, CareAssignmentStatus status, long version) {
    CareAssignmentEntity assignment =
        assignments.findById(id).orElseThrow(CareNotFoundException::new);
    CareRequestEntity request =
        requests.findByIdAndHiddenAtIsNull(assignment.getRequestId()).orElseThrow(CareNotFoundException::new);
    if (!request.getRequesterMemberId().equals(actor)
        && !assignment.getCaregiverMemberId().equals(actor)) throw new CareAccessDeniedException();
    if (assignment.getVersion() != version) throw new CareVersionConflictException();
    if (status == CareAssignmentStatus.CANCELLED_BY_REQUESTER
        && !request.getRequesterMemberId().equals(actor)) throw new CareAccessDeniedException();
    if (status == CareAssignmentStatus.CANCELLED_BY_CAREGIVER
        && !assignment.getCaregiverMemberId().equals(actor)) throw new CareAccessDeniedException();
    Instant now = Instant.now(clock);
    boolean byRequester = request.getRequesterMemberId().equals(actor);
    UUID other = byRequester ? assignment.getCaregiverMemberId() : request.getRequesterMemberId();
    if (status == CareAssignmentStatus.COMPLETED && request.getStartsAt().isAfter(now))
      throw new CareStateConflictException("Care has not started");
    assignment.transition(status, now);
    if (status == CareAssignmentStatus.COMPLETED) {
      events.publishEvent(
          new NotificationEvent(
              other,
              UuidV7.randomUuid(),
              actor,
              "CARE",
              "돌봄이 완료되었습니다",
              "\"" + request.getTitle() + "\" 돌봄이 끝났습니다. 후기를 남길 수 있습니다.",
              "/care/" + request.getId()));
    }
    if (status == CareAssignmentStatus.CANCELLED_BY_CAREGIVER
        && request.getStartsAt().isAfter(now)) {
      recruitAgain(request, assignment, now);
    } else if (status == CareAssignmentStatus.CANCELLED_BY_REQUESTER
        || status == CareAssignmentStatus.CANCELLED_BY_CAREGIVER
        || status == CareAssignmentStatus.ABORTED) {
      request.cancelMatched(now);
      requests.save(request);
      events.publishEvent(
          new NotificationEvent(
              other,
              UuidV7.randomUuid(),
              actor,
              "CARE",
              "확정된 돌봄이 취소되었습니다",
              byRequester ? "요청한 사람이 돌봄을 취소했습니다." : "돌보미가 돌봄을 취소했습니다.",
              "/care/" + request.getId()));
    }
    return assignments.saveAndFlush(assignment);
  }

  private void recruitAgain(CareRequestEntity request, CareAssignmentEntity assignment, Instant now) {
    UUID requestId = request.getId();
    UUID caregiver = assignment.getCaregiverMemberId();
    request.reopen(now);
    requests.save(request);
    applications
        .findByRequestIdAndApplicantMemberId(requestId, caregiver)
        .orElseThrow(CareNotFoundException::new)
        .giveUp(now);
    List<CareApplicationEntity> waiting =
        applications.findAllByRequestIdAndAutoDeclinedTrue(requestId);
    for (CareApplicationEntity application : waiting) {
      application.waitAgain(now);
      events.publishEvent(
          new NotificationEvent(
              application.getApplicantMemberId(),
              UuidV7.randomUuid(),
              request.getRequesterMemberId(),
              "CARE",
              "지원한 돌봄 요청이 다시 모집합니다",
              "정해졌던 돌보미가 취소해 지원이 다시 답변을 기다립니다. 어려우면 지원을 취소해 주세요.",
              "/care/" + requestId));
    }
    events.publishEvent(
        new NotificationEvent(
            request.getRequesterMemberId(),
            UuidV7.randomUuid(),
            caregiver,
            "CARE",
            "돌보미가 취소해 다시 모집합니다",
            waiting.isEmpty()
                ? "\"" + request.getTitle() + "\" 요청을 다시 열었습니다."
                : "\"" + request.getTitle() + "\" 요청을 다시 열었습니다. 기다리는 지원자가 " + waiting.size() + "명 있습니다.",
            "/care/" + requestId));
  }

  /** Only the two people of the assignment read what they wrote about it. */
  @Transactional(readOnly = true)
  List<CareFeedbackEntity> feedbacks(UUID actor, UUID assignmentId) {
    CareAssignmentEntity assignment =
        assignments.findById(assignmentId).orElseThrow(CareNotFoundException::new);
    findForParticipant(actor, assignment.getRequestId());
    return feedbacks.findByAssignmentIdOrderByCreatedAtAsc(assignmentId);
  }

  @Transactional
  CareFeedbackEntity feedback(UUID author, UUID assignmentId, String body) {
    CareAssignmentEntity a =
        assignments.findById(assignmentId).orElseThrow(CareNotFoundException::new);
    if (a.getStatus() != CareAssignmentStatus.COMPLETED)
      throw new CareStateConflictException("Feedback requires completed assignment");
    CareRequestEntity r =
        requests.findByIdAndHiddenAtIsNull(a.getRequestId()).orElseThrow(CareNotFoundException::new);
    if (!r.getRequesterMemberId().equals(author) && !a.getCaregiverMemberId().equals(author))
      throw new CareAccessDeniedException();
    if (feedbacks.existsByAssignmentIdAndAuthorMemberId(assignmentId, author))
      throw new CareStateConflictException("Feedback already exists");
    return feedbacks.saveAndFlush(new CareFeedbackEntity(assignmentId, author, body, Instant.now(clock)));
  }
}
