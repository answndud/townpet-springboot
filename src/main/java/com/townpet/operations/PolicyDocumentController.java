package com.townpet.operations;

import com.townpet.common.CurrentMember;
import com.townpet.common.DomainProblemException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.lang.Nullable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Moderators edit a draft. Readers see the text that was published last. */
@RestController
class PolicyDocumentController {
  /** Marks a value in a draft that nobody has decided yet. */
  static final String OPEN_VALUE = "[확인 필요";

  private final JdbcTemplate jdbc;
  private final Clock clock;

  PolicyDocumentController(JdbcTemplate jdbc, Clock clock) {
    this.jdbc = jdbc;
    this.clock = clock;
  }

  @GetMapping("/api/v1/policies/{key}")
  Published published(@PathVariable String key) {
    return jdbc
        .query(
            "SELECT title, body, version, published_at FROM policy_document WHERE policy_key = ?",
            (rs, row) ->
                new Published(
                    rs.getString("title"),
                    rs.getString("body"),
                    rs.getInt("version"),
                    instant(rs.getTimestamp("published_at"))),
            key)
        .stream()
        .findFirst()
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
  }

  @GetMapping("/api/admin/policies")
  @PreAuthorize("hasRole('MODERATOR')")
  Draft draft(@RequestParam(defaultValue = "TERMS") String key) {
    return jdbc
        .query(
            "SELECT policy_key, draft_title, draft_body, updated_at, published_at,"
                + " draft_title = title AND draft_body = body AS published"
                + " FROM policy_document WHERE policy_key = ?",
            (rs, row) ->
                new Draft(
                    rs.getString("policy_key"),
                    rs.getString("draft_title"),
                    rs.getString("draft_body"),
                    rs.getTimestamp("updated_at").toInstant(),
                    instant(rs.getTimestamp("published_at")),
                    rs.getBoolean("published")),
            key)
        .stream()
        .findFirst()
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
  }

  @PutMapping("/api/admin/policies")
  @Transactional
  @PreAuthorize("hasRole('MODERATOR')")
  Draft save(@CurrentMember UUID currentMemberId, @Valid @RequestBody SaveRequest request) {
    int count =
        jdbc.update(
            "UPDATE policy_document SET draft_title = ?, draft_body = ?, updated_at = ?,"
                + " updated_by = ? WHERE policy_key = ?",
            request.title(),
            request.body(),
            Timestamp.from(Instant.now(clock)),
            currentMemberId,
            request.key());
    if (count == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    record(currentMemberId, "POLICY_SAVED", request.title());
    return draft(request.key());
  }

  private void record(UUID moderator, String action, String title) {
    jdbc.update(
        "INSERT INTO moderation_action (id, actor_member_id, target_type, action, reason)"
            + " VALUES (?, ?, 'POLICY', ?, ?)",
        UUID.randomUUID(),
        moderator,
        action,
        title);
  }

  /** Keeps every published text, because members agreed to it. */
  @PostMapping("/api/admin/policies/{key}/publish")
  @Transactional
  @PreAuthorize("hasRole('MODERATOR')")
  Draft publish(@CurrentMember UUID currentMemberId, @PathVariable String key) {
    int count =
        jdbc.update(
            "UPDATE policy_document SET title = draft_title, body = draft_body, published_at = ?,"
                + " version = version + 1 WHERE policy_key = ?"
                + " AND position(? in draft_title || draft_body) = 0"
                + " AND (title <> draft_title OR body <> draft_body)",
            Timestamp.from(Instant.now(clock)),
            key,
            OPEN_VALUE);
    Draft draft = draft(key);
    if (!draft.published()) throw new PolicyNotReadyException();
    if (count > 0) {
      jdbc.update(
          "INSERT INTO policy_version (policy_key, version, title, body, published_at)"
              + " SELECT policy_key, version, title, body, published_at FROM policy_document"
              + " WHERE policy_key = ?",
          key);
      record(currentMemberId, "POLICY_PUBLISHED", draft.title());
    }
    return draft;
  }

  @Nullable
  private static Instant instant(@Nullable Timestamp time) {
    return time == null ? null : time.toInstant();
  }

  record SaveRequest(
      @NotBlank @Size(max = 40) String key,
      @NotBlank @Size(max = 160) String title,
      @NotBlank @Size(max = 20000) String body) {}

  record Published(String title, String body, int version, @Nullable Instant publishedAt) {}

  /** {@code published} says whether readers see this very text. */
  record Draft(
      String key,
      String title,
      String body,
      Instant updatedAt,
      @Nullable Instant publishedAt,
      boolean published) {}
}

final class PolicyNotReadyException extends DomainProblemException {
  PolicyNotReadyException() {
    super(HttpStatus.CONFLICT, "POLICY_NOT_READY");
  }
}
