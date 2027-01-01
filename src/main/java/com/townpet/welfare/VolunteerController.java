package com.townpet.welfare;

import com.townpet.common.CurrentMember;
import com.townpet.common.ItemPage;
import com.townpet.common.MemberOnly;
import com.townpet.member.api.MemberDirectory;
import com.townpet.member.api.PostingGuard;
import com.townpet.relationship.api.BlockDirectory;
import com.townpet.relationship.api.PostBlocks;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.*;
import org.springframework.http.*;
import org.springframework.lang.Nullable;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/volunteer")
class VolunteerController {
  private final PostBlocks postBlocks;
  private final PostingGuard guard;
  private final BlockDirectory blocks;
  private final MemberDirectory members;
  private final VolunteerService service;

  VolunteerController(VolunteerService s, MemberDirectory members, PostingGuard guard, BlockDirectory blocks,
      PostBlocks postBlocks) {
    this.postBlocks = postBlocks;
    this.blocks = blocks;
    this.members = members;
    this.guard = guard;
    service = s;
  }

  @GetMapping
  ItemPage<Response> list(
      @RequestParam(required = false) @Nullable String cursor,
      @RequestParam(defaultValue = "30") int limit,
      @CurrentMember(required = false) @Nullable UUID viewer) {
    return service
        .list(viewer == null ? Set.of() : blocks.blockedMemberIds(viewer), cursor, limit)
        .convert(this::responses);
  }

  @GetMapping("/{id}")
  Response get(@PathVariable UUID id, @CurrentMember(required = false) @Nullable UUID viewer) {
    if (postBlocks.hides("VOLUNTEER", id, viewer)) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
    return service
        .find(id)
        .map(this::withAuthor)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
  }

  @PostMapping
  @MemberOnly
  @ResponseStatus(HttpStatus.CREATED)
  Response create(@CurrentMember UUID currentMemberId, @Valid @RequestBody CreateRequest r) {
    guard.post(currentMemberId, r.title(), r.description(), r.organization(), r.location());
    return withAuthor(
        service.create(
            currentMemberId,
            r.title(),
            r.description(),
            r.organization(),
            r.location(),
            r.startsAt(),
            r.capacity()));
  }

  @PutMapping("/{id}")
  @MemberOnly
  Response update(
      @CurrentMember UUID currentMemberId,
      @PathVariable UUID id,
      @Valid @RequestBody UpdateRequest r) {
    guard.changePlan(currentMemberId, r.title(), r.description(), r.organization(), r.location());
    return withAuthor(
        service.update(
            currentMemberId,
            id,
            r.version(),
            r.title(),
            r.description(),
            r.organization(),
            r.location(),
            r.startsAt(),
            r.capacity()));
  }

  @PatchMapping("/{id}/close")
  @MemberOnly
  Response close(
      @CurrentMember UUID currentMemberId,
      @PathVariable UUID id,
      @Valid @RequestBody VersionRequest r) {
    return withAuthor(service.close(currentMemberId, id, r.version()));
  }

  @PostMapping("/{id}/applications")
  @MemberOnly
  @ResponseStatus(HttpStatus.CREATED)
  void apply(
      @CurrentMember UUID currentMemberId,
      @PathVariable UUID id,
      @Valid @RequestBody ApplyRequest r) {
    guard.respond(currentMemberId, r.message());
    service.apply(currentMemberId, id, r.message());
  }

  /** Empty for a member who has not applied. */
  @GetMapping("/{id}/applications/me")
  @MemberOnly
  ResponseEntity<ApplicationResponse> own(@CurrentMember UUID currentMemberId, @PathVariable UUID id) {
    return service
        .ownApplication(currentMemberId, id)
        .map(this::withNickname)
        .map(ResponseEntity::ok)
        .orElseGet(() -> ResponseEntity.noContent().build());
  }

  @DeleteMapping("/{id}/applications/me")
  @MemberOnly
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void withdraw(@CurrentMember UUID currentMemberId, @PathVariable UUID id) {
    service.withdraw(currentMemberId, id);
  }

  @GetMapping("/{id}/applications")
  @MemberOnly
  List<ApplicationResponse> applications(
      @CurrentMember UUID currentMemberId, @PathVariable UUID id) {
    List<VolunteerService.Application> applications = service.applications(currentMemberId, id);
    Map<UUID, String> nicknames =
        members.nicknames(
            applications.stream()
                .map(VolunteerService.Application::applicantMemberId)
                .toList());
    return applications.stream().map(application -> response(application, nicknames)).toList();
  }

  @PatchMapping("/{id}/applications/{applicationId}")
  @MemberOnly
  ApplicationResponse decide(
      @CurrentMember UUID currentMemberId,
      @PathVariable UUID id,
      @PathVariable UUID applicationId,
      @Valid @RequestBody DecisionRequest r) {
    return withNickname(service.decide(currentMemberId, id, applicationId, r.status()));
  }

  private ApplicationResponse withNickname(VolunteerService.Application application) {
    return response(application, members.nicknames(List.of(application.applicantMemberId())));
  }

  private static ApplicationResponse response(
      VolunteerService.Application a, Map<UUID, String> nicknames) {
    return new ApplicationResponse(
        a.id(),
        a.applicantMemberId(),
        nicknames.getOrDefault(a.applicantMemberId(), "회원"),
        a.message(),
        a.status(),
        a.createdAt());
  }

  private Response withAuthor(VolunteerService.Opportunity o) {
    return response(o, members.nicknames(List.of(o.publisherMemberId())));
  }

  private List<Response> responses(List<VolunteerService.Opportunity> found) {
    Map<UUID, String> nicknames =
        members.nicknames(found.stream().map(VolunteerService.Opportunity::publisherMemberId).distinct().toList());
    return found.stream().map(o -> response(o, nicknames)).toList();
  }

  private static Response response(VolunteerService.Opportunity o, Map<UUID, String> nicknames) {
    return new Response(
        o.id(),
        o.publisherMemberId(),
        o.title(),
        o.description(),
        o.organization(),
        o.location(),
        o.startsAt(),
        o.capacity(),
        o.status(),
        o.createdAt(),
        o.updatedAt(),
        o.version(),
        nicknames.getOrDefault(o.publisherMemberId(), "회원"));
  }

  record CreateRequest(
      @NotBlank @Size(max = 120) String title,
      @NotBlank @Size(max = 5000) String description,
      @NotBlank @Size(max = 160) String organization,
      @NotBlank @Size(max = 200) String location,
      @NotNull Instant startsAt,
      @Min(1) @Max(100) int capacity) {}

  record UpdateRequest(
      @NotBlank @Size(max = 120) String title,
      @NotBlank @Size(max = 5000) String description,
      @NotBlank @Size(max = 160) String organization,
      @NotBlank @Size(max = 200) String location,
      @NotNull Instant startsAt,
      @Min(1) @Max(100) int capacity,
      @NotNull @Min(0) Long version) {}

  record VersionRequest(@NotNull @Min(0) Long version) {}

  record DecisionRequest(@NotNull @Pattern(regexp = "ACCEPTED|DECLINED") String status) {}

  record ApplicationResponse(
      UUID id,
      UUID applicantMemberId,
      String applicantNickname,
      String message,
      String status,
      Instant createdAt) {}

  record ApplyRequest(@NotBlank @Size(max = 1000) String message) {}

  record Response(
      UUID id,
      UUID publisherMemberId,
      String title,
      String description,
      String organization,
      String location,
      Instant startsAt,
      int capacity,
      String status,
      Instant createdAt,
      Instant updatedAt,
      long version,
      String authorNickname) {}
}
