package com.townpet.trustsafety;

import com.townpet.common.CurrentMember;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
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
  private final ReportReview reviews;

  BulkReportController(TrustReportRepository reports, ReportReview reviews) {
    this.reports = reports;
    this.reviews = reviews;
  }

  @PatchMapping
  @Transactional
  Response update(@RequestBody @Valid Request request, @CurrentMember UUID currentMemberId) {
    List<TrustReportEntity> selected = reports.findAllById(request.ids());
    reviews.review(selected, request.status(), currentMemberId);
    return new Response(selected.size(), request.status());
  }

  record Request(
      @NotEmpty @jakarta.validation.constraints.Size(max = 100) List<UUID> ids,
      @NotBlank @Pattern(regexp = "REVIEWED|REJECTED") String status) {}

  record Response(int updated, String status) {}
}
