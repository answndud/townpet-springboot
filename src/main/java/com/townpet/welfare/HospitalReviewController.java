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
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/hospital-reviews")
@Validated
class HospitalReviewController {
  private final PostBlocks postBlocks;
  private final PostingGuard guard;
  private final BlockDirectory blocks;
  private final MemberDirectory members;
  private final HospitalReviewService service;

  HospitalReviewController(
      HospitalReviewService s, MemberDirectory members, PostingGuard guard, BlockDirectory blocks,
      PostBlocks postBlocks) {
    this.postBlocks = postBlocks;
    this.blocks = blocks;
    this.guard = guard;
    this.members = members;
    service = s;
  }

  @GetMapping
  ItemPage<Response> list(
      @RequestParam(required = false) @Size(max = 120) @Nullable String hospital,
      @RequestParam(required = false) @Nullable String cursor,
      @RequestParam(defaultValue = "30") int limit,
      @CurrentMember(required = false) @Nullable UUID viewer) {
    return service
        .list(hospital, viewer == null ? Set.of() : blocks.blockedMemberIds(viewer), cursor, limit)
        .convert(this::responses);
  }

  @GetMapping("/{id}")
  Response get(@PathVariable UUID id, @CurrentMember(required = false) @Nullable UUID viewer) {
    if (postBlocks.hides("HOSPITAL_REVIEW", id, viewer)) {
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
    guard.post(currentMemberId, r.hospitalName(), r.address(), r.body());
    return withAuthor(
        service.create(currentMemberId, r.hospitalName(), r.address(), r.rating(), r.body()));
  }

  @PutMapping("/{id}")
  @MemberOnly
  Response update(
      @CurrentMember UUID currentMemberId,
      @PathVariable UUID id,
      @Valid @RequestBody UpdateRequest r) {
    guard.edit(currentMemberId, r.hospitalName(), r.address(), r.body());
    return withAuthor(
        service.update(
            currentMemberId,
            id,
            r.version(),
            r.hospitalName(),
            r.address(),
            r.rating(),
            r.body()));
  }

  @DeleteMapping("/{id}")
  @MemberOnly
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void delete(@CurrentMember UUID currentMemberId, @PathVariable UUID id) {
    service.delete(currentMemberId, id);
  }

  private Response withAuthor(HospitalReviewService.Review r) {
    return response(r, members.nicknames(List.of(r.authorMemberId())));
  }

  private List<Response> responses(List<HospitalReviewService.Review> found) {
    Map<UUID, String> nicknames =
        members.nicknames(found.stream().map(HospitalReviewService.Review::authorMemberId).distinct().toList());
    return found.stream().map(r -> response(r, nicknames)).toList();
  }

  private static Response response(HospitalReviewService.Review r, Map<UUID, String> nicknames) {
    return new Response(
        r.id(),
        r.authorMemberId(),
        r.hospitalName(),
        r.address(),
        r.rating(),
        r.body(),
        r.createdAt(),
        r.updatedAt(),
        r.version(),
        nicknames.getOrDefault(r.authorMemberId(), "회원"));
  }

  record CreateRequest(
      @NotBlank @Size(max = 160) String hospitalName,
      @NotBlank @Size(max = 240) String address,
      @Min(1) @Max(5) int rating,
      @NotBlank @Size(max = 5000) String body) {}

  record UpdateRequest(
      @NotBlank @Size(max = 160) String hospitalName,
      @NotBlank @Size(max = 240) String address,
      @Min(1) @Max(5) int rating,
      @NotBlank @Size(max = 5000) String body,
      @NotNull @Min(0) Long version) {}

  record Response(
      UUID id,
      UUID authorMemberId,
      String hospitalName,
      String address,
      int rating,
      String body,
      Instant createdAt,
      Instant updatedAt,
      long version,
      String authorNickname) {}
}
