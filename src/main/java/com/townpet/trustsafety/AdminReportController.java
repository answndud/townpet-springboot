package com.townpet.trustsafety;

import com.townpet.common.CurrentMember;
import com.townpet.common.ModeratedContent;
import com.townpet.engagement.api.CommentModeration;
import com.townpet.member.api.MemberDirectory;
import com.townpet.publication.api.PublicationModeration;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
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
  private static final int EXCERPT = 200;
  private final TrustReportRepository reports;
  private final ReportReview reviews;
  private final CommentModeration comments;
  private final PublicationModeration publications;
  private final List<ModeratedContent> contents;
  private final MemberDirectory members;

  AdminReportController(
      TrustReportRepository reports,
      ReportReview reviews,
      CommentModeration comments,
      PublicationModeration publications,
      List<ModeratedContent> contents,
      MemberDirectory members) {
    this.reports = reports;
    this.reviews = reviews;
    this.comments = comments;
    this.publications = publications;
    this.contents = contents;
    this.members = members;
  }

  @GetMapping
  List<TrustReportController.ReportResponse> list(
      @RequestParam(defaultValue = "OPEN") @Pattern(regexp = "OPEN|REVIEWED|REJECTED")
          String status) {
    List<TrustReportEntity> found =
        "OPEN".equals(status)
            ? reports.findTop100ByStatusOrderByCreatedAtAscIdAsc(status)
            : reports.findLastReviewed(status, Limit.of(100));
    return found.stream()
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
    reviews.review(List.of(report), request.status(), currentMemberId);
    return response(report);
  }

  @GetMapping("/{id}")
  ReportDetail get(@PathVariable UUID id) {
    TrustReportEntity report =
        reports.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    return new ReportDetail(
        report.getId(),
        report.getTargetType(),
        report.getTargetId(),
        report.getReason(),
        report.getDetail(),
        report.getStatus(),
        report.getCreatedAt(),
        reports.countByTargetTypeAndTargetIdAndStatus(
            report.getTargetType(), report.getTargetId(), "OPEN"),
        target(report.getTargetType(), report.getTargetId()).orElse(null));
  }

  /** Empty when the reported post is gone. */
  private Optional<Target> target(String type, UUID id) {
    return switch (type) {
      case "COMMENT" ->
          comments
              .find(id)
              .map(
                  comment ->
                      target(
                          null,
                          comment.body(),
                          comment.authorMemberId(),
                          comment.path() + "#comments",
                          "ACTIVE".equals(comment.lifecycle())));
      case "MEMBER" ->
          members
              .findPublicProfile(id)
              .map(
                  member ->
                      target(
                          member.nickname(),
                          member.bio() == null ? "" : member.bio(),
                          id,
                          "/admin/members/" + id,
                          true));
      case "PUBLICATION" ->
          publications
              .find(id)
              .map(
                  post ->
                      target(
                          post.title(), post.body(), post.authorMemberId(), null, post.visible()));
      default ->
          contents.stream()
              .filter(content -> content.kind().equals(type))
              .findFirst()
              .flatMap(content -> content.find(id))
              .map(
                  item ->
                      target(
                          item.title(),
                          item.excerpt(),
                          item.authorMemberId(),
                          path(item),
                          item.hiddenAt() == null));
    };
  }

  @Nullable
  private String path(ModeratedContent.Item item) {
    return contents.stream()
        .filter(content -> content.kind().equals(item.kind()))
        .findFirst()
        .map(content -> content.path(item.id()))
        .orElse(null);
  }

  private Target target(
      @Nullable String title,
      String body,
      @Nullable UUID author,
      @Nullable String path,
      boolean visible) {
    // Counted in whole characters, because half an emoji cannot be sent.
    String excerpt =
        body.codePointCount(0, body.length()) > EXCERPT
            ? body.substring(0, body.offsetByCodePoints(0, EXCERPT)) + "..."
            : body;
    String nickname = author == null ? null : members.nicknames(List.of(author)).get(author);
    return new Target(title, excerpt, author, nickname, path, visible);
  }

  /** {@code openReports} counts the unsettled reports about the same target, this one included. */
  record ReportDetail(
      UUID id,
      String targetType,
      UUID targetId,
      String reason,
      @Nullable String detail,
      String status,
      Instant createdAt,
      int openReports,
      @Nullable Target target) {}

  /** Only a comment has no title. Only a comment, a sighting or a member says where it is. */
  record Target(
      @Nullable String title,
      String excerpt,
      @Nullable UUID authorMemberId,
      @Nullable String authorNickname,
      @Nullable String path,
      boolean visible) {}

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
