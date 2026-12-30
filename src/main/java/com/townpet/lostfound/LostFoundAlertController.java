package com.townpet.lostfound;

import com.townpet.common.CurrentMember;
import com.townpet.common.MemberOnly;
import com.townpet.media.api.PostPictures;
import com.townpet.member.api.MemberDirectory;
import com.townpet.member.api.PostingGuard;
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
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/lost-found/alerts")
class LostFoundAlertController {
  private final PostingGuard guard;
  private final LostFoundAlertService alerts;
  private final MemberDirectory members;
  private final PostPictures pictures;

  LostFoundAlertController(
      LostFoundAlertService alerts,
      MemberDirectory members,
      PostPictures pictures,
      PostingGuard guard) {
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
            request.title(),
            request.description(),
            request.lastSeenAt(),
            request.latitude(),
            request.longitude()));
  }

  @GetMapping
  List<AlertResponse> list(
      @org.springframework.web.bind.annotation.RequestParam(required = false)
          LostFoundAlertKind kind,
      @org.springframework.web.bind.annotation.RequestParam(defaultValue = "20") int limit,
      @org.springframework.web.bind.annotation.RequestParam(required = false) Double latitude,
      @org.springframework.web.bind.annotation.RequestParam(required = false) Double longitude,
      @org.springframework.web.bind.annotation.RequestParam(required = false)
          Integer radiusMeters) {
    if (limit < 1 || limit > 50) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "limit must be between 1 and 50");
    }
    boolean anyRadius = latitude != null || longitude != null || radiusMeters != null;
    boolean completeRadius = latitude != null && longitude != null && radiusMeters != null;
    if (anyRadius && !completeRadius) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "radius filter requires all parameters");
    }
    if (completeRadius
        && (latitude < -90
            || latitude > 90
            || longitude < -180
            || longitude > 180
            || radiusMeters < 1
            || radiusMeters > 100_000)) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid radius filter");
    }
    List<LostFoundAlertService.AlertView> found =
        alerts.listActive(
            Optional.ofNullable(kind),
            limit,
            Optional.ofNullable(latitude),
            Optional.ofNullable(longitude),
            Optional.ofNullable(radiusMeters));
    Map<UUID, String> images =
        pictures.addresses(found.stream().map(LostFoundAlertService.AlertView::id).toList());
    return found.stream()
        .map(alert -> toResponse(alert, null, images.get(alert.id())))
        .toList();
  }

  @GetMapping("/{alertId}")
  AlertResponse get(@PathVariable UUID alertId) {
    return alerts
        .find(alertId)
        .map(
            alert ->
                toResponse(
                    alert,
                    members
                        .nicknames(List.of(alert.reporterMemberId()))
                        .get(alert.reporterMemberId()),
                    null))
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
            request.title(),
            request.description(),
            request.lastSeenAt(),
            request.latitude(),
            request.longitude()));
  }

  @org.springframework.web.bind.annotation.PatchMapping("/{alertId}/status")
  @MemberOnly
  AlertResponse changeStatus(
      @CurrentMember UUID currentMemberId,
      @PathVariable UUID alertId,
      @Valid @RequestBody ChangeStatusRequest request) {
    return toResponse(
        alerts.changeStatus(
            currentMemberId,
            alertId,
            request.status(),
            request.resolutionOutcome(),
            request.closeReason(),
            request.reopenReason()));
  }

  private static AlertResponse toResponse(LostFoundAlertService.AlertView alert) {
    return toResponse(alert, null, null);
  }

  private static AlertResponse toResponse(
      LostFoundAlertService.AlertView alert, @Nullable String reporterNickname, @Nullable String imageUrl) {
    return new AlertResponse(
        alert.id(),
        alert.reporterMemberId(),
        reporterNickname,
        alert.kind(),
        alert.status(),
        alert.title(),
        alert.description(),
        alert.lastSeenAt(),
        new ApproximateLocation(alert.latitude(), alert.longitude()),
        alert.resolutionOutcome(),
        alert.closeReason(),
        alert.createdAt(),
        alert.updatedAt(),
        alert.version(),
        imageUrl);
  }

  record CreateAlertRequest(
      @NotNull LostFoundAlertKind kind,
      @NotBlank @Size(max = 120) String title,
      @NotBlank @Size(max = 5000) String description,
      @NotNull Instant lastSeenAt,
      @DecimalMin("-90.0") @DecimalMax("90.0") double latitude,
      @DecimalMin("-180.0") @DecimalMax("180.0") double longitude) {}

  record UpdateAlertRequest(
      @NotBlank @Size(max = 120) String title,
      @NotBlank @Size(max = 5000) String description,
      @NotNull Instant lastSeenAt,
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
      LostFoundAlertStatus status,
      String title,
      String description,
      Instant lastSeenAt,
      ApproximateLocation approximateLocation,
      String resolutionOutcome,
      String closeReason,
      Instant createdAt,
      Instant updatedAt,
      long version,
      @Nullable String imageUrl) {}

  record ApproximateLocation(double latitude, double longitude) {}
}
