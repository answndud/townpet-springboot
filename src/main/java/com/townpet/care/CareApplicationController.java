package com.townpet.care;

import com.townpet.common.CurrentMember;
import com.townpet.common.MemberOnly;
import com.townpet.member.api.MemberDirectory;
import com.townpet.member.api.PostingGuard;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/care/requests/{requestId}/applications")
class CareApplicationController {
  private final PostingGuard guard;
  private final CareApplicationService applications;
  private final MemberDirectory members;

  CareApplicationController(
      CareApplicationService applications, PostingGuard guard, MemberDirectory members) {
    this.members = members;
    this.guard = guard;
    this.applications = applications;
  }

  @GetMapping
  @MemberOnly
  List<Response> list(
      @CurrentMember UUID currentMemberId, @PathVariable UUID requestId) {
    List<CareApplicationEntity> found = applications.listForRequester(currentMemberId, requestId);
    Map<UUID, String> nicknames =
        members.nicknames(found.stream().map(CareApplicationEntity::getApplicantMemberId).toList());
    return found.stream().map(application -> response(application, nicknames)).toList();
  }

  /** Empty for a member who has not applied. */
  @GetMapping("/me")
  @MemberOnly
  ResponseEntity<Response> own(@CurrentMember UUID currentMemberId, @PathVariable UUID requestId) {
    return applications
        .ownApplication(currentMemberId, requestId)
        .map(this::response)
        .map(ResponseEntity::ok)
        .orElseGet(() -> ResponseEntity.noContent().build());
  }

  @DeleteMapping("/me")
  @MemberOnly
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void withdraw(@CurrentMember UUID currentMemberId, @PathVariable UUID requestId) {
    applications.withdraw(currentMemberId, requestId);
  }

  @PostMapping
  @MemberOnly
  ResponseEntity<Response> apply(
      @CurrentMember UUID currentMemberId,
      @PathVariable UUID requestId,
      @Valid @RequestBody ApplyRequest request) {
    guard.respond(currentMemberId, request.message());
    return ResponseEntity.status(HttpStatus.CREATED)
        .body(response(applications.apply(currentMemberId, requestId, request.message())));
  }

  @PatchMapping("/{applicationId}")
  @MemberOnly
  Response decide(
      @CurrentMember UUID currentMemberId,
      @PathVariable UUID requestId,
      @PathVariable UUID applicationId,
      @Valid @RequestBody DecisionRequest request) {
    return response(
        applications.decide(
            currentMemberId, requestId, applicationId, request.status(), request.version()));
  }

  private Response response(CareApplicationEntity a) {
    return response(a, members.nicknames(List.of(a.getApplicantMemberId())));
  }

  private static Response response(CareApplicationEntity a, Map<UUID, String> nicknames) {
    return new Response(
        a.getId(),
        a.getRequestId(),
        a.getApplicantMemberId(),
        nicknames.getOrDefault(a.getApplicantMemberId(), "회원"),
        a.getMessage(),
        a.getStatus(),
        a.getCreatedAt(),
        a.getUpdatedAt(),
        a.getVersion());
  }

  record ApplyRequest(@NotBlank @Size(max = 2000) String message) {}

  record DecisionRequest(@NotNull CareApplicationStatus status, @NotNull @Min(0) Long version) {}

  record Response(
      UUID id,
      UUID requestId,
      UUID applicantMemberId,
      String applicantNickname,
      String message,
      CareApplicationStatus status,
      Instant createdAt,
      Instant updatedAt,
      long version) {}
}
