package com.townpet.care;

import com.townpet.common.CurrentMember;
import com.townpet.common.MemberOnly;
import com.townpet.member.api.PostingGuard;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/care")
class CareAssignmentController {
  private final PostingGuard guard;
  private final CareAssignmentService service;

  CareAssignmentController(CareAssignmentService s, PostingGuard guard) {
    this.guard = guard;
    service = s;
  }

  @GetMapping("/requests/{requestId}/assignment")
  @MemberOnly
  Response assignment(@CurrentMember UUID currentMemberId, @PathVariable UUID requestId) {
    return response(service.findForParticipant(currentMemberId, requestId));
  }

  @PostMapping("/requests/{requestId}/applications/{applicationId}/accept")
  @MemberOnly
  Response accept(
      @CurrentMember UUID currentMemberId,
      @PathVariable UUID requestId,
      @PathVariable UUID applicationId,
      @Valid @RequestBody VersionRequest r) {
    return response(service.accept(currentMemberId, requestId, applicationId, r.version()));
  }

  @PatchMapping("/assignments/{assignmentId}/status")
  @MemberOnly
  Response status(
      @CurrentMember UUID currentMemberId,
      @PathVariable UUID assignmentId,
      @Valid @RequestBody DecisionRequest r) {
    return response(service.transition(currentMemberId, assignmentId, r.status(), r.version()));
  }

  @GetMapping("/assignments/{assignmentId}/feedback")
  @MemberOnly
  List<FeedbackResponse> feedbacks(
      @CurrentMember UUID currentMemberId, @PathVariable UUID assignmentId) {
    return service.feedbacks(currentMemberId, assignmentId).stream()
        .map(CareAssignmentController::response)
        .toList();
  }

  @PostMapping("/assignments/{assignmentId}/feedback")
  @MemberOnly
  FeedbackResponse feedback(
      @CurrentMember UUID currentMemberId,
      @PathVariable UUID assignmentId,
      @Valid @RequestBody FeedbackRequest r) {
    guard.respond(currentMemberId, r.body());
    return response(service.feedback(currentMemberId, assignmentId, r.body()));
  }

  private static FeedbackResponse response(CareFeedbackEntity f) {
    return new FeedbackResponse(
        f.getId(), f.getAssignmentId(), f.getAuthorMemberId(), f.getBody(), f.getCreatedAt());
  }

  private static Response response(CareAssignmentEntity a) {
    return new Response(
        a.getId(),
        a.getRequestId(),
        a.getCaregiverMemberId(),
        a.getStatus(),
        a.getCreatedAt(),
        a.getUpdatedAt(),
        a.getVersion());
  }

  record VersionRequest(@NotNull @Min(0) Long version) {}

  record DecisionRequest(@NotNull CareAssignmentStatus status, @NotNull @Min(0) Long version) {}

  record FeedbackRequest(@NotBlank @Size(max = 2000) String body) {}

  record Response(
      UUID id,
      UUID requestId,
      UUID caregiverMemberId,
      CareAssignmentStatus status,
      Instant createdAt,
      Instant updatedAt,
      long version) {}

  record FeedbackResponse(
      UUID id, UUID assignmentId, UUID authorMemberId, String body, Instant createdAt) {}
}
