package com.townpet.welfare;

import com.townpet.catalog.api.Neighborhoods;
import com.townpet.common.CurrentMember;
import com.townpet.common.ItemPage;
import com.townpet.common.MemberOnly;
import com.townpet.member.api.MemberDirectory;
import com.townpet.member.api.PostingGuard;
import com.townpet.relationship.api.BlockDirectory;
import com.townpet.relationship.api.PostBlocks;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/adoptions")
public class AdoptionController {
  private final PostBlocks postBlocks;
  private final PostingGuard guard;
  private final BlockDirectory blocks;
  private final MemberDirectory members;
  private final AdoptionService adoptions;
  private final Neighborhoods neighborhoods;

  AdoptionController(
      AdoptionService adoptions, MemberDirectory members, PostingGuard guard, BlockDirectory blocks,
      PostBlocks postBlocks, Neighborhoods neighborhoods) {
    this.neighborhoods = neighborhoods;
    this.postBlocks = postBlocks;
    this.blocks = blocks;
    this.guard = guard;
    this.members = members;
    this.adoptions = adoptions;
  }

  @GetMapping
  ItemPage<Response> list(
      @RequestParam(required = false) @Nullable String cursor,
      @RequestParam(defaultValue = "20") int limit,
      @CurrentMember(required = false) @Nullable UUID viewer) {
    return adoptions
        .list(viewer == null ? Set.of() : blocks.blockedMemberIds(viewer), cursor, limit)
        .convert(this::responses);
  }

  @GetMapping("/{id}")
  Response get(@PathVariable UUID id, @CurrentMember(required = false) @Nullable UUID viewer) {
    if (postBlocks.hides("ADOPTION", id, viewer)) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
    return adoptions
        .find(id)
        .map(this::withAuthor)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
  }

  @PostMapping
  @MemberOnly
  @ResponseStatus(HttpStatus.CREATED)
  Response create(
      @CurrentMember UUID currentMemberId, @Valid @RequestBody CreateRequest request) {
    guard.post(currentMemberId, request.title(), request.description(), request.breed());
    neighborhoods.requireKnown(request.neighborhoodId());
    return withAuthor(
        adoptions.create(
            currentMemberId,
            request.title(),
            request.description(),
            request.species(),
            request.breed(),
            request.neighborhoodId()));
  }

  @PutMapping("/{id}")
  @MemberOnly
  Response update(
      @CurrentMember UUID currentMemberId,
      @PathVariable UUID id,
      @Valid @RequestBody UpdateRequest request) {
    guard.edit(currentMemberId, request.title(), request.description(), request.breed());
    neighborhoods.requireKnown(request.neighborhoodId());
    return withAuthor(
        adoptions.update(
            currentMemberId,
            id,
            request.version(),
            request.title(),
            request.description(),
            request.species(),
            request.breed(),
            request.neighborhoodId()));
  }

  @PatchMapping("/{id}/status")
  @MemberOnly
  Response changeStatus(
      @CurrentMember UUID currentMemberId,
      @PathVariable UUID id,
      @Valid @RequestBody StatusRequest request) {
    return withAuthor(
        adoptions.changeStatus(currentMemberId, id, request.version(), request.status()));
  }

  private Response withAuthor(AdoptionService.Listing item) {
    return response(item, members.nicknames(List.of(item.publisherMemberId())));
  }

  private List<Response> responses(List<AdoptionService.Listing> found) {
    Map<UUID, String> nicknames =
        members.nicknames(found.stream().map(AdoptionService.Listing::publisherMemberId).distinct().toList());
    return found.stream().map(item -> response(item, nicknames)).toList();
  }

  private static Response response(AdoptionService.Listing item, Map<UUID, String> nicknames) {
    return new Response(
        item.id(),
        item.publisherMemberId(),
        item.neighborhoodId(),
        item.title(),
        item.description(),
        item.species(),
        item.breed(),
        item.status(),
        item.createdAt(),
        item.updatedAt(),
        item.version(),
        nicknames.getOrDefault(item.publisherMemberId(), "회원"));
  }

  record CreateRequest(
      @NotBlank @Size(max = 120) String title,
      @NotBlank @Size(max = 5000) String description,
      @NotBlank @Size(max = 30) String species,
      @Nullable @Size(max = 80) String breed,
      @Nullable UUID neighborhoodId) {}

  record UpdateRequest(
      @NotBlank @Size(max = 120) String title,
      @NotBlank @Size(max = 5000) String description,
      @NotBlank @Size(max = 30) String species,
      @Nullable @Size(max = 80) String breed,
      @Nullable UUID neighborhoodId,
      @NotNull @Min(0) Long version) {}

  record StatusRequest(
      @NotNull @Pattern(regexp = "OPEN|RESERVED|ADOPTED") String status,
      @NotNull @Min(0) Long version) {}

  public record Response(
      UUID id,
      UUID publisherMemberId,
      UUID neighborhoodId,
      String title,
      String description,
      String species,
      String breed,
      String status,
      Instant createdAt,
      Instant updatedAt,
      long version,
      String authorNickname) {}
}
