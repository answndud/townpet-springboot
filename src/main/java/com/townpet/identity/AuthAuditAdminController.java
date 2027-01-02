package com.townpet.identity;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.lang.Nullable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/auth-audits")
@PreAuthorize("hasRole('MODERATOR')")
class AuthAuditAdminController {
  private final JdbcTemplate jdbc;

  AuthAuditAdminController(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  /** The failures of one day are one line, so that they cannot push the other records off the list. */
  @GetMapping
  List<Response> list() {
    return jdbc.query(
        """
        SELECT a.*, m.nickname, COALESCE(c.role = 'MODERATOR', false) AS moderator
        FROM (
            SELECT member_id, action, max(created_at) AS last_at, count(*) AS times
            FROM identity_auth_audit
            GROUP BY member_id, action,
                CASE WHEN action IN ('LOGIN_FAILED', 'MFA_FAILED', 'MFA_RECOVERY_FAILED')
                    THEN CAST(CAST(created_at AT TIME ZONE 'Asia/Seoul' AS date) AS text)
                    ELSE CAST(id AS text) END
            ORDER BY last_at DESC, action
            LIMIT 100
        ) a
        LEFT JOIN member_account m ON m.id = a.member_id
        LEFT JOIN identity_credential c ON c.member_id = a.member_id
        ORDER BY a.last_at DESC, a.action
        """,
        (row, index) ->
            new Response(
                row.getObject("member_id", UUID.class),
                row.getString("nickname"),
                row.getBoolean("moderator"),
                row.getString("action"),
                row.getTimestamp("last_at").toInstant(),
                row.getInt("times")));
  }

  @GetMapping("/export")
  ResponseEntity<byte[]> export() {
    StringBuilder csv = new StringBuilder("member_id,action,created_at,times\n");
    for (Response item : list())
      csv.append(item.memberId())
          .append(',')
          .append(item.action())
          .append(',')
          .append(item.createdAt())
          .append(',')
          .append(item.times())
          .append('\n');
    return ResponseEntity.ok()
        .contentType(MediaType.parseMediaType("text/csv"))
        .body(csv.toString().getBytes(StandardCharsets.UTF_8));
  }

  record Response(
      @Nullable UUID memberId,
      @Nullable String nickname,
      boolean moderator,
      String action,
      Instant createdAt,
      int times) {}
}
