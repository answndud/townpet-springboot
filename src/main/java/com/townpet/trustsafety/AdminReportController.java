package com.townpet.trustsafety;

import com.townpet.common.CurrentMember;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin/reports")
@PreAuthorize("hasRole('MODERATOR')")
@Validated
class AdminReportController {
  private final TrustReportRepository reports;
  private final Clock clock;

  AdminReportController(TrustReportRepository reports, Clock clock) {
    this.reports = reports;
    this.clock = clock;
  }

  @GetMapping
  List<TrustReportController.ReportResponse> list(
      @RequestParam(defaultValue = "OPEN") @Pattern(regexp = "OPEN|REVIEWED|REJECTED")
          String status) {
    return reports.findTop100ByStatusOrderByCreatedAtAscIdAsc(status).stream()
        .map(AdminReportController::response)
        .toList();
  }

  @PatchMapping("/{id}")
  @Transactional
  TrustReportController.ReportResponse review(
      @PathVariable UUID id,
      @Valid @RequestBody TrustReportController.ReviewRequest request,
      @CurrentMember UUID currentMemberId) {
    TrustReportEntity report =
        reports.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    report.review(request.status(), currentMemberId, Instant.now(clock));
    return response(report);
  }

  @GetMapping("/{id}")
  TrustReportController.ReportResponse get(@PathVariable UUID id) {
    return reports
        .findById(id)
        .map(AdminReportController::response)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
  }

  private static TrustReportController.ReportResponse response(TrustReportEntity r) {
    return new TrustReportController.ReportResponse(
        r.getId(),
        r.getReporterMemberId(),
        r.getTargetType(),
        r.getTargetId(),
        r.getReason(),
        r.getDetail(),
        r.getStatus(),
        r.getCreatedAt());
  }
}
