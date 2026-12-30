package com.townpet.localguide;

import com.townpet.common.UuidV7;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Saving also sets the date readers see as the day the guide was last checked. */
@RestController
@RequestMapping("/api/admin/guides")
@PreAuthorize("hasRole('MODERATOR')")
class AdminLocalResourceController {
  private final LocalResourceRepository resources;
  private final Clock clock;

  AdminLocalResourceController(LocalResourceRepository resources, Clock clock) {
    this.resources = resources;
    this.clock = clock;
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  LocalResourceController.ResourceResponse create(@Valid @RequestBody GuideRequest request) {
    return LocalResourceController.toResponse(
        resources.save(
            new LocalResourceEntity(
                UuidV7.randomUuid(),
                request.kind(),
                request.title().trim(),
                request.summary().trim(),
                request.content().trim(),
                request.sourceName().trim(),
                request.sourceUrl(),
                Instant.now(clock))));
  }

  @PutMapping("/{id}")
  LocalResourceController.ResourceResponse update(
      @PathVariable UUID id, @Valid @RequestBody GuideRequest request) {
    LocalResourceEntity guide =
        resources
            .findById(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    guide.update(
        request.kind(),
        request.title().trim(),
        request.summary().trim(),
        request.content().trim(),
        request.sourceName().trim(),
        request.sourceUrl(),
        Instant.now(clock));
    return LocalResourceController.toResponse(resources.save(guide));
  }

  record GuideRequest(
      @NotNull LocalResourceKind kind,
      @NotBlank @Size(max = 160) String title,
      @NotBlank @Size(max = 500) String summary,
      @NotBlank @Size(max = 10000) String content,
      @NotBlank @Size(max = 120) String sourceName,
      @Nullable @Size(max = 500) @Pattern(regexp = "https://\\S+") String sourceUrl) {}
}
