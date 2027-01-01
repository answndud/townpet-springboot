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
        assignments.findByRequestId(requestId).orElseThrow(CareNotFoundException::new);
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
    if (assignments.findByRequestId(requestId).isPresent())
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
    assignment.transition(status, now);
    if (status == CareAssignmentStatus.CANCELLED_BY_REQUESTER
        || status == CareAssignmentStatus.CANCELLED_BY_CAREGIVER
        || status == CareAssignmentStatus.ABORTED) {
      request.cancelMatched(now);
      requests.save(request);
      boolean byRequester = request.getRequesterMemberId().equals(actor);
      events.publishEvent(
          new NotificationEvent(
              byRequester ? assignment.getCaregiverMemberId() : request.getRequesterMemberId(),
              UuidV7.randomUuid(),
              actor,
              "CARE",
              "확정된 돌봄이 취소되었습니다",
              byRequester ? "요청한 사람이 돌봄을 취소했습니다." : "돌보미가 돌봄을 취소했습니다.",
              "/care/" + request.getId()));
    }
    return assignments.saveAndFlush(assignment);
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
