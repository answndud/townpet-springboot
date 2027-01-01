package com.townpet.lostfound;

import com.townpet.catalog.api.Neighborhoods;
import com.townpet.common.CurrentMember;
import com.townpet.common.ItemPage;
import com.townpet.common.MemberOnly;
import com.townpet.media.api.PostPictures;
import com.townpet.member.api.MemberDirectory;
import com.townpet.member.api.PostingGuard;
import com.townpet.relationship.api.BlockDirectory;
import com.townpet.relationship.api.PostBlocks;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/lost-found/alerts")
class LostFoundAlertController {
  private final PostBlocks postBlocks;
  private final PostingGuard guard;
  private final LostFoundAlertService alerts;
  private final MemberDirectory members;
  private final PostPictures pictures;
  private final BlockDirectory blocks;
  private final Neighborhoods neighborhoods;

  LostFoundAlertController(
      LostFoundAlertService alerts,
      MemberDirectory members,
      PostPictures pictures,
      PostingGuard guard,
      BlockDirectory blocks,
      Neighborhoods neighborhoods,
      PostBlocks postBlocks) {
    this.postBlocks = postBlocks;
    this.neighborhoods = neighborhoods;
    this.blocks = blocks;
    this.pictures = pictures;
    this.guard = guard;
    this.alerts = alerts;
    this.members = members;
  }

  @PostMapping
  @MemberOnly
  @ResponseStatus(HttpStatus.CREATED)
  AlertResponse create(
      @CurrentMember UUID currentMemberId,
      @Valid @RequestBody CreateAlertRequest request) {
    guard.post(currentMemberId, request.title(), request.description());
    return toResponse(
        alerts.create(
            currentMemberId,
            request.kind(),
            request.animalKind(),
            request.title(),
            request.description(),
            request.lastSeenAt(),
            new Place(request.neighborhoodId(), request.latitude(), request.longitude())));
  }

  @GetMapping
  ItemPage<AlertResponse> list(
      @RequestParam(required = false) @Nullable LostFoundAlertKind kind,
      @RequestParam(required = false) @Nullable AnimalKind animalKind,
      @RequestParam(defaultValue = "") String q,
      @RequestParam(required = false) @Nullable UUID neighborhoodId,
      @RequestParam(required = false) @Nullable Double latitude,
      @RequestParam(required = false) @Nullable Double longitude,
      @RequestParam(required = false) @Nullable Integer radiusMeters,
      @RequestParam(required = false) @Nullable String cursor,
      @RequestParam(defaultValue = "20") int limit,
      @CurrentMember(required = false) @Nullable UUID viewer) {
    if (q.length() > 120)
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid search filter");
    return alerts
        .listActive(
            kind,
            animalKind,
            q.trim(),
            area(neighborhoodId, latitude, longitude, radiusMeters),
            viewer == null ? Set.of() : blocks.blockedMemberIds(viewer),
            cursor,
            limit)
        .convert(this::responses);
  }

  private LostFoundAlertService.@Nullable Area area(
      @Nullable UUID neighborhoodId,
      @Nullable Double latitude,
      @Nullable Double longitude,
      @Nullable Integer radiusMeters) {
    if (neighborhoodId != null) {
      if (latitude != null || longitude != null || radiusMeters == null || !allowed(radiusMeters))
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid radius filter");
      Neighborhoods.Surroundings around = neighborhoods.around(neighborhoodId, radiusMeters);
      return new LostFoundAlertService.Area(
          around.ids(), around.latitude(), around.longitude(), radiusMeters);
    }
    if (latitude == null && longitude == null && radiusMeters == null) return null;
    if (latitude == null || longitude == null || radiusMeters == null) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "radius filter requires all parameters");
    }
    if (latitude < -90
        || latitude > 90
        || longitude < -180
        || longitude > 180
        || !allowed(radiusMeters)) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid radius filter");
    }
    return new LostFoundAlertService.Area(Set.of(), latitude, longitude, radiusMeters);
  }

  private static boolean allowed(int radiusMeters) {
    return radiusMeters >= 1 && radiusMeters <= 100_000;
  }

  private List<AlertResponse> responses(List<LostFoundAlertService.AlertView> found) {
    Map<UUID, String> images =
        pictures.addresses(found.stream().map(LostFoundAlertService.AlertView::id).toList());
    Map<UUID, String> places =
        neighborhoods.names(found.stream().map(alert -> alert.place().neighborhoodId()).toList());
    return found.stream()
        .map(alert -> toResponse(alert, null, images.get(alert.id()), places))
        .toList();
  }

  @GetMapping("/{alertId}")
  AlertResponse get(
      @PathVariable UUID alertId, @CurrentMember(required = false) @Nullable UUID viewer) {
    if (postBlocks.hides("LOST_FOUND", alertId, viewer)) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
    return alerts
        .find(alertId)
        .map(
            alert ->
                toResponse(
                    alert,
                    members
                        .nicknames(List.of(alert.reporterMemberId()))
                        .get(alert.reporterMemberId()),
                    null,
                    placeNames(alert)))
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
  }

  @org.springframework.web.bind.annotation.PutMapping("/{alertId}")
  @MemberOnly
  AlertResponse update(
      @CurrentMember UUID currentMemberId,
      @PathVariable UUID alertId,
      @Valid @RequestBody UpdateAlertRequest request) {
    guard.edit(currentMemberId, request.title(), request.description());
    return toResponse(
        alerts.update(
            currentMemberId,
            alertId,
            request.version(),
            request.animalKind(),
            request.title(),
            request.description(),
            request.lastSeenAt(),
            new Place(request.neighborhoodId(), request.latitude(), request.longitude())));
  }

  @org.springframework.web.bind.annotation.PatchMapping("/{alertId}/status")
  @MemberOnly
  AlertResponse changeStatus(
      @CurrentMember UUID currentMemberId,
      @PathVariable UUID alertId,
      @Valid @RequestBody ChangeStatusRequest request) {
    String[] texts = {request.resolutionOutcome(), request.closeReason(), request.reopenReason()};
    if (request.status() == LostFoundAlertStatus.ACTIVE) guard.edit(currentMemberId, texts);
    else guard.close(currentMemberId, texts);
    return toResponse(
        alerts.changeStatus(
            currentMemberId,
            alertId,
            request.status(),
            request.resolutionOutcome(),
            request.closeReason(),
            request.reopenReason()));
  }

  private Map<UUID, String> placeNames(LostFoundAlertService.AlertView alert) {
    return neighborhoods.names(Collections.singletonList(alert.place().neighborhoodId()));
  }

  private AlertResponse toResponse(LostFoundAlertService.AlertView alert) {
    return toResponse(alert, null, null, placeNames(alert));
  }

  private static AlertResponse toResponse(
      LostFoundAlertService.AlertView alert,
      @Nullable String reporterNickname,
      @Nullable String imageUrl,
      Map<UUID, String> places) {
    UUID neighborhoodId = alert.place().neighborhoodId();
    return new AlertResponse(
        alert.id(),
        alert.reporterMemberId(),
        reporterNickname,
        alert.kind(),
        alert.animalKind(),
        alert.status(),
        alert.title(),
        alert.description(),
        alert.lastSeenAt(),
        ApproximateLocation.of(alert.place()),
        neighborhoodId,
        neighborhoodId == null ? null : places.get(neighborhoodId),
        alert.resolutionOutcome(),
        alert.closeReason(),
        alert.createdAt(),
        alert.updatedAt(),
        alert.version(),
        imageUrl);
  }

  record CreateAlertRequest(
      @NotNull LostFoundAlertKind kind,
      @Nullable AnimalKind animalKind,
      @NotBlank @Size(max = 120) String title,
      @NotBlank @Size(max = 5000) String description,
      @NotNull Instant lastSeenAt,
      @Nullable UUID neighborhoodId,
      @Nullable @DecimalMin("-90.0") @DecimalMax("90.0") Double latitude,
      @Nullable @DecimalMin("-180.0") @DecimalMax("180.0") Double longitude) {}

  record UpdateAlertRequest(
      @Nullable AnimalKind animalKind,
      @NotBlank @Size(max = 120) String title,
      @NotBlank @Size(max = 5000) String description,
      @NotNull Instant lastSeenAt,
      @Nullable UUID neighborhoodId,
      @Nullable @DecimalMin("-90.0") @DecimalMax("90.0") Double latitude,
      @Nullable @DecimalMin("-180.0") @DecimalMax("180.0") Double longitude,
      @NotNull @Min(0) Long version) {}

  record ChangeStatusRequest(
      @NotNull LostFoundAlertStatus status,
      @Size(max = 500) String resolutionOutcome,
      @Size(max = 500) String closeReason,
      @Size(max = 500) String reopenReason) {}

  record AlertResponse(
      UUID id,
      UUID reporterMemberId,
      @Nullable String reporterNickname,
      LostFoundAlertKind kind,
      AnimalKind animalKind,
      LostFoundAlertStatus status,
      String title,
      String description,
      Instant lastSeenAt,
      @Nullable ApproximateLocation approximateLocation,
      @Nullable UUID neighborhoodId,
      @Nullable String neighborhoodName,
      String resolutionOutcome,
      String closeReason,
      Instant createdAt,
      Instant updatedAt,
      long version,
      @Nullable String imageUrl) {}
}
