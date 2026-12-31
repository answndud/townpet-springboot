package com.townpet.care;

import com.townpet.common.CurrentMember;
import com.townpet.common.ItemPage;
import com.townpet.common.MemberOnly;
import com.townpet.member.api.MemberDirectory;
import com.townpet.member.api.PostingGuard;
import com.townpet.relationship.api.BlockDirectory;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.*;
import org.springframework.http.*;
import org.springframework.lang.Nullable;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/care/requests")
class CareRequestController {
  private final PostingGuard guard;
  private final BlockDirectory blocks;
  private final MemberDirectory members;
  private final CareRequestService requests;

  CareRequestController(
      CareRequestService requests, MemberDirectory members, PostingGuard guard, BlockDirectory blocks) {
    this.blocks = blocks;
    this.guard = guard;
    this.members = members;
    this.requests = requests;
  }

  @GetMapping
  ItemPage<Response> open(
      @RequestParam(required = false) @Nullable String cursor,
      @RequestParam(defaultValue = "30") int limit,
      @CurrentMember(required = false) @Nullable UUID viewer) {
    return requests
        .open(viewer == null ? Set.of() : blocks.blockedMemberIds(viewer), cursor, limit)
        .convert(this::responses);
  }

  @GetMapping("/{id}")
  Response get(@PathVariable UUID id) {
    return requests
        .get(id)
        .map(this::withAuthor)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
  }

  @PostMapping
  @MemberOnly
  ResponseEntity<Response> create(
      @CurrentMember UUID currentMemberId, @Valid @RequestBody CreateRequest request) {
    guard.post(currentMemberId, request.title(), request.description(), request.location(), request.rewardHint());
    Response response =
        withAuthor(
            requests
                .create(
                    currentMemberId,
                    request.title(),
                    request.description(),
                    request.location(),
                    request.startsAt(),
                    request.endsAt(),
                    request.rewardHint())
                .request());
    return ResponseEntity.status(HttpStatus.CREATED).body(response);
  }

  @PutMapping("/{id}")
  @MemberOnly
  Response update(
      @CurrentMember UUID currentMemberId,
      @PathVariable UUID id,
      @Valid @RequestBody UpdateRequest request) {
    guard.edit(
        currentMemberId,
        request.title(),
        request.description(),
        request.location(),
        request.rewardHint());
    requests.update(
        currentMemberId,
        id,
        request.version(),
        request.title(),
        request.description(),
        request.location(),
        request.startsAt(),
        request.endsAt(),
        request.rewardHint());
    return get(id);
  }

  @PatchMapping("/{id}/cancel")
  @MemberOnly
  Response cancel(
      @CurrentMember UUID currentMemberId,
      @PathVariable UUID id,
      @Valid @RequestBody VersionRequest request) {
    requests.cancel(currentMemberId, id, request.version());
    return get(id);
  }

  private Response withAuthor(CareRequestEntity r) {
    return response(r, members.nicknames(List.of(r.getRequesterMemberId())));
  }

  private List<Response> responses(List<CareRequestEntity> found) {
    Map<UUID, String> nicknames =
        members.nicknames(found.stream().map(CareRequestEntity::getRequesterMemberId).distinct().toList());
    return found.stream().map(r -> response(r, nicknames)).toList();
  }

  private static Response response(CareRequestEntity r, Map<UUID, String> nicknames) {
    return new Response(
        r.getId(),
        r.getRequesterMemberId(),
        r.getTitle(),
        r.getDescription(),
        r.getLocation(),
        r.getStartsAt(),
        r.getEndsAt(),
        r.getRewardHint(),
        r.getStatus(),
        r.getCreatedAt(),
        r.getUpdatedAt(),
        r.getVersion(),
        nicknames.getOrDefault(r.getRequesterMemberId(), "회원"));
  }

  record CreateRequest(
      @NotBlank @Size(max = 120) String title,
      @NotBlank @Size(max = 5000) String description,
      @NotBlank @Size(max = 200) String location,
      @NotNull Instant startsAt,
      @NotNull Instant endsAt,
      @Size(max = 200) String rewardHint) {}

  record UpdateRequest(
      @NotBlank @Size(max = 120) String title,
      @NotBlank @Size(max = 5000) String description,
      @NotBlank @Size(max = 200) String location,
      @NotNull Instant startsAt,
      @NotNull Instant endsAt,
      @Size(max = 200) String rewardHint,
      @NotNull @Min(0) Long version) {}

  record VersionRequest(@NotNull @Min(0) Long version) {}

  record Response(
      UUID id,
      UUID requesterMemberId,
      String title,
      String description,
      String location,
      Instant startsAt,
      Instant endsAt,
      @Nullable String rewardHint,
      CareRequestStatus status,
      Instant createdAt,
      Instant updatedAt,
      long version,
      String authorNickname) {}
}
