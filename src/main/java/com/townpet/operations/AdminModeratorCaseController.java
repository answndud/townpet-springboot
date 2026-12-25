package com.townpet.operations;

import com.townpet.common.CurrentMember;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.lang.Nullable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('MODERATOR')")
class AdminModeratorCaseController {
  private final JdbcTemplate jdbc;

  AdminModeratorCaseController(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @GetMapping({"/care-feedbacks", "/hospital-review-flags"})
  List<CaseResponse> list(jakarta.servlet.http.HttpServletRequest request) {
    String caseType = caseType(request.getRequestURI());
    return jdbc.query(
        "SELECT id, case_type, target_type, target_id, subject, detail, status, created_at, resolved_at "
            + "FROM moderator_case WHERE case_type = ? ORDER BY created_at DESC LIMIT 100",
        (rs, row) ->
            new CaseResponse(
                rs.getObject("id", UUID.class),
                rs.getString("case_type"),
                rs.getString("target_type"),
                rs.getObject("target_id", UUID.class),
                rs.getString("subject"),
                rs.getString("detail"),
                rs.getString("status"),
                rs.getTimestamp("created_at").toInstant(),
                resolvedAt(rs)),
        caseType);
  }

  @PatchMapping({"/care-feedbacks/{id}", "/hospital-review-flags/{id}"})
  @Transactional
  CaseResponse review(
      @PathVariable UUID id,
      @Valid @RequestBody ReviewRequest request,
      @CurrentMember UUID currentMemberId) {
    if (!Set.of("REVIEWED", "DISMISSED").contains(request.status())) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported case status");
    }
    int updated =
        jdbc.update(
            "UPDATE moderator_case SET status = ?, resolved_at = CURRENT_TIMESTAMP, resolved_by = ? "
                + "WHERE id = ? AND status = 'OPEN'",
            request.status(),
            currentMemberId,
            id);
    if (updated == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    return find(id);
  }

  private CaseResponse find(UUID id) {
    return jdbc.queryForObject(
        "SELECT id, case_type, target_type, target_id, subject, detail, status, created_at, resolved_at FROM moderator_case WHERE id = ?",
        (rs, row) ->
            new CaseResponse(
                rs.getObject("id", UUID.class),
                rs.getString("case_type"),
                rs.getString("target_type"),
                rs.getObject("target_id", UUID.class),
                rs.getString("subject"),
                rs.getString("detail"),
                rs.getString("status"),
                rs.getTimestamp("created_at").toInstant(),
                resolvedAt(rs)),
        id);
  }

  private static String caseType(String path) {
    if (path.endsWith("/care-feedbacks")) return "CARE_FEEDBACK";
    if (path.endsWith("/hospital-review-flags")) return "HOSPITAL_REVIEW";
    throw new ResponseStatusException(HttpStatus.NOT_FOUND);
  }

  private static @Nullable Instant resolvedAt(java.sql.ResultSet rs) throws java.sql.SQLException {
    java.sql.Timestamp timestamp = rs.getTimestamp("resolved_at");
    return timestamp == null ? null : timestamp.toInstant();
  }

  record ReviewRequest(
      @NotBlank @jakarta.validation.constraints.Pattern(regexp = "REVIEWED|DISMISSED")
          String status) {}

  record CaseResponse(
      UUID id,
      String caseType,
      String targetType,
      UUID targetId,
      String subject,
      String detail,
      String status,
      Instant createdAt,
      @Nullable Instant resolvedAt) {}
}
