package com.townpet.operations;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Finds a member and shows what an operator needs to decide about them. */
@RestController
@RequestMapping("/api/admin/members")
@PreAuthorize("hasRole('MODERATOR')")
class AdminMemberController {
  private static final int LIMIT = 50;

  private static final String MEMBER =
      """
      SELECT a.id, a.nickname, c.email, c.role, a.created_at,
             NOT c.enabled AND (c.suspended_until IS NULL OR c.suspended_until > ?) AS suspended,
             c.suspended_until, c.suspension_reason
      FROM member_account a JOIN identity_credential c ON c.member_id = a.id
      """;

  /** Everything the member wrote, also what is hidden or deleted. */
  private static final String POSTS =
      """
      WITH posts AS (
        SELECT 'PUBLICATION' AS kind, id, title, created_at, lifecycle <> 'ACTIVE' AS hidden,
               '/posts/' || id AS path FROM publication WHERE author_member_id = ?
        UNION ALL SELECT 'MARKETPLACE', id, title, created_at, hidden_at IS NOT NULL,
               '/marketplace/' || id FROM market_listing WHERE owner_member_id = ?
        UNION ALL SELECT 'ADOPTION', id, title, created_at, hidden_at IS NOT NULL,
               '/adoptions/' || id FROM adoption_listing WHERE publisher_member_id = ?
        UNION ALL SELECT 'LOST_FOUND', id, title, created_at, hidden_at IS NOT NULL,
               '/lost-found/' || id FROM lost_found_alert WHERE reporter_member_id = ?
        UNION ALL SELECT 'GATHERING', id, title, created_at, hidden_at IS NOT NULL,
               '/gatherings/' || id FROM gathering WHERE host_member_id = ?
        UNION ALL SELECT 'CARE_REQUEST', id, title, created_at, hidden_at IS NOT NULL,
               '/care/' || id FROM care_request WHERE requester_member_id = ?
        UNION ALL SELECT 'VOLUNTEER', id, title, created_at, hidden_at IS NOT NULL,
               '/volunteer/' || id FROM volunteer_opportunity WHERE publisher_member_id = ?
        UNION ALL SELECT 'HOSPITAL_REVIEW', id, hospital_name, created_at, hidden_at IS NOT NULL,
               '/hospital-reviews/' || id FROM hospital_review WHERE author_member_id = ?
        UNION ALL SELECT 'SIGHTING', id, LEFT(description, 100), created_at,
               hidden_at IS NOT NULL OR deleted_at IS NOT NULL,
               '/lost-found/' || alert_id || '#sighting-' || id
               FROM lost_found_sighting_report WHERE reporter_member_id = ?
      )
      """;

  private final JdbcTemplate jdbc;
  private final Clock clock;

  AdminMemberController(JdbcTemplate jdbc, Clock clock) {
    this.jdbc = jdbc;
    this.clock = clock;
  }

  /** A POST, because an email address in the URL would end up in the access log. */
  @PostMapping("/search")
  List<Member> search(@Valid @RequestBody SearchRequest request) {
    String text = request.query().trim().replaceAll("([\\\\%_])", "\\\\$1");
    Timestamp now = Timestamp.from(Instant.now(clock));
    return jdbc.query(
        MEMBER
            + " WHERE (a.nickname ILIKE ? OR c.email::text ILIKE ?)"
            + (request.suspendedOnly()
                ? " AND c.role = 'MEMBER' AND NOT c.enabled"
                    + " AND (c.suspended_until IS NULL OR c.suspended_until > ?)"
                    + " ORDER BY c.suspended_until NULLS LAST, a.id"
                : " AND ?::timestamptz IS NOT NULL ORDER BY a.created_at DESC, a.id DESC")
            + " LIMIT "
            + LIMIT,
        (row, index) -> member(row),
        now,
        "%" + text + "%",
        "%" + text + "%",
        now);
  }

  @GetMapping("/{id}")
  Detail detail(@PathVariable UUID id) {
    Member member =
        jdbc
            .query(
                MEMBER + " WHERE a.id = ?",
                (row, index) -> member(row),
                Timestamp.from(Instant.now(clock)),
                id)
            .stream()
            .findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    List<Post> posts =
        jdbc.query(
            POSTS + " SELECT * FROM posts ORDER BY created_at DESC, id DESC LIMIT " + LIMIT,
            (row, index) ->
                new Post(
                    row.getString("kind"),
                    row.getObject("id", UUID.class),
                    row.getString("title"),
                    row.getString("path"),
                    row.getBoolean("hidden"),
                    row.getTimestamp("created_at").toInstant()),
            id, id, id, id, id, id, id, id, id);
    List<Report> reports =
        jdbc.query(
            POSTS
                + " SELECT r.id, r.target_type, r.reason, r.status, r.created_at"
                + " FROM trust_report r WHERE EXISTS (SELECT 1 FROM posts p"
                + " WHERE p.kind = r.target_type AND p.id = r.target_id)"
                + " OR (r.target_type = 'COMMENT' AND r.target_id IN"
                + " (SELECT c.id FROM engagement_comment c WHERE c.author_member_id = ?))"
                + " OR (r.target_type = 'MEMBER' AND r.target_id = ?)"
                + " ORDER BY r.created_at DESC, r.id DESC LIMIT "
                + LIMIT,
            (row, index) ->
                new Report(
                    row.getObject("id", UUID.class),
                    row.getString("target_type"),
                    row.getString("reason"),
                    row.getString("status"),
                    row.getTimestamp("created_at").toInstant()),
            id, id, id, id, id, id, id, id, id, id, id);
    List<Action> actions =
        jdbc.query(
            "SELECT id, target_type, action, reason, created_at FROM moderation_action"
                + " WHERE target_member_id = ? ORDER BY created_at DESC, id DESC LIMIT "
                + LIMIT,
            (row, index) ->
                new Action(
                    row.getObject("id", UUID.class),
                    row.getString("target_type"),
                    row.getString("action"),
                    row.getString("reason"),
                    row.getTimestamp("created_at").toInstant()),
            id);
    return new Detail(member, posts, reports, actions);
  }

  private static Member member(ResultSet row) throws SQLException {
    boolean suspended = row.getBoolean("suspended");
    Timestamp until = row.getTimestamp("suspended_until");
    return new Member(
        row.getObject("id", UUID.class),
        row.getString("nickname"),
        row.getString("email"),
        row.getString("role"),
        row.getTimestamp("created_at").toInstant(),
        suspended,
        !suspended || until == null ? null : until.toInstant(),
        suspended ? row.getString("suspension_reason") : null);
  }

  record SearchRequest(@Size(max = 320) String query, boolean suspendedOnly) {
    SearchRequest {
      query = query == null ? "" : query;
    }
  }

  record Member(
      UUID id,
      String nickname,
      String email,
      String role,
      Instant joinedAt,
      boolean suspended,
      @Nullable Instant suspendedUntil,
      @Nullable String suspensionReason) {}

  record Post(
      String kind, UUID id, String title, String path, boolean hidden, Instant createdAt) {}

  record Report(UUID id, String targetType, String reason, String status, Instant createdAt) {}

  record Action(
      UUID id, String targetType, String action, @Nullable String reason, Instant createdAt) {}

  record Detail(Member member, List<Post> posts, List<Report> reports, List<Action> actions) {}
}
