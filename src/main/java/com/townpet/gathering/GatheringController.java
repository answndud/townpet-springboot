package com.townpet.gathering;

import com.townpet.catalog.api.Neighborhoods;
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
import java.util.Map;
import org.springframework.http.*;
import org.springframework.lang.Nullable;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/gatherings")
class GatheringController {
  private final PostBlocks postBlocks;
  private final PostingGuard guard;
  private final BlockDirectory blocks;
  private final MemberDirectory members;
  private final GatheringService service;
  private final Neighborhoods neighborhoods;

  GatheringController(GatheringService service, MemberDirectory members, PostingGuard guard, BlockDirectory blocks, Neighborhoods neighborhoods,
      PostBlocks postBlocks) {
    this.postBlocks = postBlocks;
    this.neighborhoods = neighborhoods;
    this.blocks = blocks;
    this.members = members;
    this.guard = guard;
    this.service = service;
  }

  @GetMapping
  ItemPage<Response> list(
      @RequestParam(required = false) @Nullable UUID neighborhoodId,
      @RequestParam(required = false) @Nullable String cursor,
      @RequestParam(defaultValue = "30") int limit,
      @CurrentMember(required = false) @Nullable UUID viewer) {
    return service
        .list(viewer == null ? Set.of() : blocks.blockedMemberIds(viewer), neighborhoodId, cursor, limit)
        .convert(this::responses);
  }

  @GetMapping("/{id}")
  Response get(@PathVariable UUID id, @CurrentMember(required = false) @Nullable UUID currentMemberId) {
    if (postBlocks.hides("GATHERING", id, currentMemberId)) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
    return withAuthor(service.get(id, currentMemberId));
  }

  @PostMapping
  @MemberOnly
  @ResponseStatus(HttpStatus.CREATED)
  Response create(
      @CurrentMember UUID currentMemberId, @Valid @RequestBody CreateRequest r) {
    guard.post(currentMemberId, r.title(), r.description(), r.location());
    neighborhoods.requireKnown(r.neighborhoodId());
    return withAuthor(
        service.create(
            currentMemberId,
            r.title(),
            r.description(),
            r.location(),
            r.startsAt(),
            r.capacity(),
            r.neighborhoodId()));
  }

  @PutMapping("/{id}")
  @MemberOnly
  Response update(
      @CurrentMember UUID currentMemberId,
      @PathVariable UUID id,
      @Valid @RequestBody UpdateRequest r) {
    guard.changePlan(currentMemberId, r.title(), r.description(), r.location());
    neighborhoods.requireKnown(r.neighborhoodId());
    return withAuthor(
        service.update(
            id,
            currentMemberId,
            r.version(),
            r.title(),
            r.description(),
            r.location(),
            r.startsAt(),
            r.capacity(),
            r.neighborhoodId()));
  }

  @GetMapping("/{id}/participants")
  @MemberOnly
  List<Participant> participants(@CurrentMember UUID currentMemberId, @PathVariable UUID id) {
    List<UUID> joined = service.participants(id, currentMemberId);
    Map<UUID, String> nicknames = members.nicknames(joined);
    return joined.stream()
        .map(member -> new Participant(member, nicknames.getOrDefault(member, "회원")))
        .toList();
  }

  @PostMapping("/{id}/participants")
  @MemberOnly
  Response join(@CurrentMember UUID currentMemberId, @PathVariable UUID id) {
    guard.respond(currentMemberId);
    return withAuthor(service.join(id, currentMemberId));
  }

  @DeleteMapping("/{id}/participants/me")
  @MemberOnly
  Response leave(@CurrentMember UUID currentMemberId, @PathVariable UUID id) {
    return withAuthor(service.leave(id, currentMemberId));
  }

  @DeleteMapping("/{id}/participants/{memberId}")
  @MemberOnly
  Response removeParticipant(
      @CurrentMember UUID currentMemberId, @PathVariable UUID id, @PathVariable UUID memberId) {
    return withAuthor(service.removeParticipant(id, currentMemberId, memberId));
  }

  @PatchMapping("/{id}/cancel")
  @MemberOnly
  Response cancel(@CurrentMember UUID currentMemberId, @PathVariable UUID id) {
    return withAuthor(service.cancel(id, currentMemberId));
  }

  private Response withAuthor(GatheringService.GatheringView g) {
    return response(
        g,
        members.nicknames(List.of(g.hostMemberId())),
        neighborhoods.names(Collections.singletonList(g.neighborhoodId())));
  }

  private List<Response> responses(List<GatheringService.GatheringView> found) {
    Map<UUID, String> nicknames =
        members.nicknames(found.stream().map(GatheringService.GatheringView::hostMemberId).distinct().toList());
    Map<UUID, String> places =
        neighborhoods.names(found.stream().map(GatheringService.GatheringView::neighborhoodId).toList());
    return found.stream().map(g -> response(g, nicknames, places)).toList();
  }

  private static Response response(GatheringService.GatheringView g, Map<UUID, String> nicknames, Map<UUID, String> places) {
    return new Response(
        g.id(),
        g.hostMemberId(),
        g.title(),
        g.description(),
        g.location(),
        g.startsAt(),
        g.capacity(),
        g.participantCount(),
        g.status(),
        g.joined(),
        g.version(),
        nicknames.getOrDefault(g.hostMemberId(), "회원"),
        g.neighborhoodId(),
        g.neighborhoodId() == null ? null : places.get(g.neighborhoodId()));
  }

  record CreateRequest(
      @NotBlank @Size(max = 160) String title,
      @NotBlank @Size(max = 5000) String description,
      @NotBlank @Size(max = 200) String location,
      @NotNull Instant startsAt,
      @Min(2) @Max(100) int capacity,
      @Nullable UUID neighborhoodId) {}

  record Participant(UUID memberId, String nickname) {}

  record UpdateRequest(
      @NotBlank @Size(max = 160) String title,
      @NotBlank @Size(max = 5000) String description,
      @NotBlank @Size(max = 200) String location,
      @NotNull Instant startsAt,
      @Min(2) @Max(100) int capacity,
      @Nullable UUID neighborhoodId,
      @NotNull @Min(0) Long version) {}

  record Response(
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
      String authorNickname,
      @Nullable UUID neighborhoodId,
      @Nullable String neighborhoodName) {}
}
