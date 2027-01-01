package com.townpet.lostfound;

import com.townpet.catalog.api.Neighborhoods;
import com.townpet.common.CurrentMember;
import com.townpet.common.MemberOnly;
import com.townpet.member.api.MemberDirectory;
import com.townpet.member.api.PostingGuard;
import com.townpet.relationship.api.PostBlocks;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/lost-found")
class LostFoundSightingController {
  private final PostBlocks postBlocks;
  private final PostingGuard guard;
  private final MemberDirectory members;
  private final Neighborhoods neighborhoods;
  private final LostFoundSightingService sightings;
  private final LostFoundExactLocationService exactLocations;

  LostFoundSightingController(
      LostFoundSightingService sightings, LostFoundExactLocationService exactLocations, PostingGuard guard,
      MemberDirectory members, Neighborhoods neighborhoods,
      PostBlocks postBlocks) {
    this.postBlocks = postBlocks;
    this.neighborhoods = neighborhoods;
    this.members = members;
    this.guard = guard;
    this.sightings = sightings;
    this.exactLocations = exactLocations;
  }

  @PostMapping("/alerts/{alertId}/sightings")
  @MemberOnly
  @ResponseStatus(HttpStatus.CREATED)
  SightingResponse create(
      @CurrentMember UUID currentMemberId,
      @PathVariable UUID alertId,
      @Valid @RequestBody CreateSightingRequest request) {
    guard.respond(currentMemberId, request.description());
    try {
      return toResponse(
          sightings.create(
              currentMemberId,
              alertId,
              request.seenAt(),
              request.description(),
              new Place(request.neighborhoodId(), request.latitude(), request.longitude()),
              request.exactLatitude(),
              request.exactLongitude()));
    } catch (IllegalArgumentException exception) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Exact location is incomplete");
    }
  }

  @GetMapping("/alerts/{alertId}/sightings")
  List<SightingResponse> list(
      @PathVariable UUID alertId,
      @org.springframework.web.bind.annotation.RequestParam(defaultValue = "20") int limit,
      @CurrentMember(required = false) @Nullable UUID viewer) {
    if (postBlocks.hides("LOST_FOUND", alertId, viewer)) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
    if (limit < 1 || limit > 50) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "limit must be between 1 and 50");
    }
    return toResponses(sightings.listForAlert(alertId, limit), viewer);
  }

  @GetMapping("/sightings/{sightingId}")
  SightingResponse get(
      @PathVariable UUID sightingId, @CurrentMember(required = false) @Nullable UUID viewer) {
    return sightings
        .find(sightingId)
        .filter(sighting -> !postBlocks.hides("LOST_FOUND", sighting.alertId(), viewer))
        .map(this::toResponse)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
  }

  @PutMapping("/sightings/{sightingId}")
  @MemberOnly
  SightingResponse update(
      @CurrentMember UUID currentMemberId,
      @PathVariable UUID sightingId,
      @Valid @RequestBody UpdateSightingRequest request) {
    guard.edit(currentMemberId, request.description());
    return toResponse(
        sightings.update(
            currentMemberId,
            sightingId,
            request.version(),
            request.seenAt(),
            request.description(),
            new Place(request.neighborhoodId(), request.latitude(), request.longitude())));
  }

  @DeleteMapping("/sightings/{sightingId}")
  @MemberOnly
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void delete(@CurrentMember UUID currentMemberId, @PathVariable UUID sightingId) {
    sightings.delete(currentMemberId, sightingId);
  }

  @GetMapping("/sightings/{sightingId}/exact-location")
  @MemberOnly
  ExactLocationResponse getExactLocation(
      @CurrentMember UUID currentMemberId, @PathVariable UUID sightingId) {
    return exactLocations
        .getForAlertOwner(sightingId, currentMemberId)
        .map(
            location ->
                new ExactLocationResponse(
                    location.sightingId(), location.latitude(), location.longitude()))
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
  }

  private SightingResponse toResponse(LostFoundSightingService.SightingView sighting) {
    return toResponses(List.of(sighting), null).getFirst();
  }

  private List<SightingResponse> toResponses(
      List<LostFoundSightingService.SightingView> found, @Nullable UUID viewer) {
    Map<UUID, String> nicknames =
        members.nicknames(
            found.stream()
                .map(LostFoundSightingService.SightingView::reporterMemberId)
                .distinct()
                .toList());
    Map<UUID, String> places =
        neighborhoods.names(
            found.stream().map(sighting -> sighting.place().neighborhoodId()).toList());
    return found.stream()
        .map(
            sighting ->
                toResponse(
                    sighting, nicknames.get(sighting.reporterMemberId()), places, viewer))
        .toList();
  }

  private static SightingResponse toResponse(
      LostFoundSightingService.SightingView sighting,
      @Nullable String nickname,
      Map<UUID, String> places,
      @Nullable UUID viewer) {
    UUID neighborhoodId = sighting.place().neighborhoodId();
    return new SightingResponse(
        sighting.id(),
        sighting.alertId(),
        sighting.reporterMemberId(),
        nickname,
        sighting.seenAt(),
        sighting.description(),
        ApproximateLocation.of(sighting.place()),
        neighborhoodId,
        neighborhoodId == null ? null : places.get(neighborhoodId),
        sighting.createdAt(),
        sighting.version(),
        sighting.exactFor(viewer));
  }

  record CreateSightingRequest(
      @NotNull Instant seenAt,
      @NotBlank @Size(max = 2000) String description,
      @Nullable UUID neighborhoodId,
      @DecimalMin("-90.0") @DecimalMax("90.0") @Nullable Double latitude,
      @DecimalMin("-180.0") @DecimalMax("180.0") @Nullable Double longitude,
      @DecimalMin("-90.0") @DecimalMax("90.0") Double exactLatitude,
      @DecimalMin("-180.0") @DecimalMax("180.0") Double exactLongitude) {}

  /** Without a neighborhood and a point the place stays as it is. */
  record UpdateSightingRequest(
      @NotNull Instant seenAt,
      @NotBlank @Size(max = 2000) String description,
      @Nullable UUID neighborhoodId,
      @DecimalMin("-90.0") @DecimalMax("90.0") @Nullable Double latitude,
      @DecimalMin("-180.0") @DecimalMax("180.0") @Nullable Double longitude,
      @NotNull @Min(0) Long version) {}

  record SightingResponse(
      UUID id,
      UUID alertId,
      UUID reporterMemberId,
      @Nullable String reporterNickname,
      Instant seenAt,
      String description,
      @Nullable ApproximateLocation approximateLocation,
      @Nullable UUID neighborhoodId,
      @Nullable String neighborhoodName,
      Instant createdAt,
      long version,
      boolean exactLocationAvailable) {}

  record ExactLocationResponse(UUID sightingId, double latitude, double longitude) {}
}
