package com.townpet.trustsafety;

import com.townpet.common.CurrentMember;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/reports/bulk")
@PreAuthorize("hasRole('MODERATOR')")
class BulkReportController {
  private final TrustReportRepository reports;
  private final Clock clock;

  BulkReportController(TrustReportRepository reports, Clock clock) {
    this.reports = reports;
    this.clock = clock;
  }

  @PatchMapping
  @Transactional
  Response update(@RequestBody @Valid Request request, @CurrentMember UUID currentMemberId) {
    Instant now = Instant.now(clock);
    List<TrustReportEntity> selected = reports.findAllById(request.ids());
    selected.forEach(report -> report.review(request.status(), currentMemberId, now));
    return new Response(selected.size(), request.status());
  }

  record Request(
      @NotEmpty @jakarta.validation.constraints.Size(max = 100) List<UUID> ids,
      @NotBlank @Pattern(regexp = "REVIEWED|REJECTED") String status) {}

  record Response(int updated, String status) {}
}
