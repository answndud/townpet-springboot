package com.townpet.trustsafety;

import com.townpet.common.CurrentMember;
import com.townpet.common.ClientAddress;
import com.townpet.common.MemberOrAnonymousOnly;
import com.townpet.common.RequestRateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import org.jspecify.annotations.Nullable;
import com.townpet.common.ModeratedContent;
import com.townpet.common.UuidV7;
import com.townpet.engagement.api.CommentModeration;
import com.townpet.member.api.MemberDirectory;
import com.townpet.notification.api.OperatorAlert;
import com.townpet.publication.api.PublicationModeration;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Clock;
import java.time.Instant;
import java.util.*;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.*;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping({"/api/v1/trust-reports", "/api/reports"})
@Validated
class TrustReportController {
  private final TrustReportRepository reports;
  private final Clock clock;
  private final ReportReview reviews;
  private final CommentModeration comments;
  private final PublicationModeration publications;
  private final List<ModeratedContent> contents;
  private final RequestRateLimiter limiter;
  private final ClientAddress clientAddress;
  private final MemberDirectory members;
  private final ApplicationEventPublisher events;
  private final TransactionTemplate transaction;

  TrustReportController(TrustReportRepository reports, CommentModeration comments,
      List<ModeratedContent> contents, RequestRateLimiter limiter, ClientAddress clientAddress,
      Clock clock, ReportReview reviews, MemberDirectory members,
      ApplicationEventPublisher events, TransactionTemplate transaction,
      PublicationModeration publications) {
    this.publications = publications;
    this.events = events;
    this.transaction = transaction;
    this.members = members;
    this.reviews = reviews;
    this.limiter = limiter;
    this.clientAddress = clientAddress;
    this.reports = reports;
    this.comments = comments;
    this.contents = contents;
    this.clock = clock;
  }

  @PostMapping
  @MemberOrAnonymousOnly
  @ResponseStatus(HttpStatus.CREATED)
  ReportResponse create(
      @CurrentMember(required = false) @Nullable UUID member,
      @Valid @RequestBody CreateRequest r,
      HttpServletRequest httpRequest) {
    if ("MEMBER".equals(r.targetType()) && r.targetId().equals(member)) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cannot report oneself");
    }
    if (!isReportable(r.targetType(), r.targetId())) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
    if (member == null) {
      requireGuestCapacity(clientAddress.resolve(httpRequest), r);
    } else {
      limiter.requireCapacity("member-report", member.toString(), 20, Duration.ofHours(1));
    }
    if (member != null && reports
        .findByReporterMemberIdAndTargetTypeAndTargetId(member, r.targetType(), r.targetId())
        .isPresent()) throw new ResponseStatusException(HttpStatus.CONFLICT, "Already reported");
    TrustReportEntity report =
        new TrustReportEntity(
            UuidV7.randomUuid(),
            member,
            r.targetType(),
            r.targetId(),
            r.reason(),
            r.detail(),
            Instant.now(clock));
    transaction.executeWithoutResult(
        status -> {
          // Later reports of the same thing are shown together with the first one.
          boolean first =
              reports.countByTargetTypeAndTargetIdAndStatus(r.targetType(), r.targetId(), "OPEN")
                  == 0;
          reports.save(report);
          if (first) {
            events.publishEvent(
                new OperatorAlert(
                    "REPORT",
                    "새 신고가 들어왔습니다",
                    "신고 화면에서 확인해 주세요.",
                    "/admin/reports/" + report.getId()));
          }
        });
    return response(report);
  }

  /** A guest leaves no name, so the limiter alone keeps one address from reporting twice. */
  private void requireGuestCapacity(String address, CreateRequest r) {
    limiter.requireCapacity("guest-report", address, 5, Duration.ofHours(1));
    try {
      limiter.requireCapacity(
          "guest-report-target", address + ":" + r.targetId(), 1, Duration.ofDays(1));
    } catch (ResponseStatusException repeated) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, "Already reported");
    }
  }

  private boolean isReportable(String type, UUID id) {
    if ("PUBLICATION".equals(type)) {
      return publications.find(id).filter(PublicationModeration.PostView::visible).isPresent();
    }
    if ("COMMENT".equals(type)) return comments.isActive(id);
    if ("MEMBER".equals(type)) return members.exists(id);
    return contents.stream()
        .filter(content -> content.kind().equals(type))
        .findFirst()
        .orElseThrow(
            () ->
                new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported report target"))
        .find(id)
        .filter(item -> item.hiddenAt() == null)
        .isPresent();
  }

  @GetMapping
  @org.springframework.security.access.prepost.PreAuthorize("hasRole('MODERATOR')")
  List<ReportResponse> queue(
      @RequestParam(defaultValue = "OPEN") @Pattern(regexp = "OPEN|REVIEWED|REJECTED")
          String status) {
    return reports.findTop100ByStatusOrderByCreatedAtAscIdAsc(status).stream()
        .map(TrustReportController::response)
        .toList();
  }

  @PatchMapping("/{id}")
  @org.springframework.security.access.prepost.PreAuthorize("hasRole('MODERATOR')")
  @org.springframework.transaction.annotation.Transactional
  ReportResponse review(
      @PathVariable UUID id,
      @Valid @RequestBody ReviewRequest r,
      @CurrentMember UUID currentMemberId) {
    TrustReportEntity report =
        reports.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    reviews.review(List.of(report), r.status(), currentMemberId);
    return response(report);
  }

  private static ReportResponse response(TrustReportEntity r) {
    return new ReportResponse(
        r.getId(),
        r.getReporterMemberId(),
        r.getTargetType(),
        r.getTargetId(),
        r.getReason(),
        r.getDetail(),
        r.getStatus(),
        r.getCreatedAt());
  }

  record CreateRequest(
      @NotBlank @Size(max = 30) String targetType,
      @NotNull UUID targetId,
      @NotBlank @Size(max = 40) String reason,
      @Size(max = 1000) String detail) {}

  record ReviewRequest(@NotBlank @Pattern(regexp = "REVIEWED|REJECTED") String status) {}

  record ReportResponse(
      UUID id,
      @Nullable UUID reporterMemberId,
      String targetType,
      UUID targetId,
      String reason,
      String detail,
      String status,
      Instant createdAt) {}
}
