package com.townpet.operations;

import com.townpet.common.CurrentMember;
import com.townpet.common.LikePattern;
import com.townpet.common.PageCursor;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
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

  /** A member who deleted the account has no credential, but may have left posts. */
  private static final String MEMBER =
      """
      SELECT a.id, a.nickname, c.email, COALESCE(c.role, 'MEMBER') AS role, a.created_at,
             a.deleted_at,
             COALESCE(NOT c.enabled AND (c.suspended_until IS NULL OR c.suspended_until > ?), FALSE)
                 AS suspended,
             c.suspended_until, c.suspension_reason
      FROM member_account a LEFT JOIN identity_credential c ON c.member_id = a.id
      """;

  private final JdbcTemplate jdbc;
  private final Clock clock;

  AdminMemberController(JdbcTemplate jdbc, Clock clock) {
    this.jdbc = jdbc;
    this.clock = clock;
  }

  /** A POST, because an email address in the URL would end up in the access log. */
  @PostMapping("/search")
  MemberPage search(
      @CurrentMember UUID moderator, @Valid @RequestBody SearchRequest request) {
    boolean firstPage = request.cursor() == null || request.cursor().isBlank();
    // Who looked for a member is kept, but not for whom: that may be an email address.
    if (firstPage && !request.query().isBlank()) {
      jdbc.update(
          "INSERT INTO moderation_action (id, actor_member_id, target_type, action)"
              + " VALUES (?, ?, 'MEMBER', 'SEARCHED')",
          UUID.randomUUID(),
          moderator);
    }
    String text = LikePattern.containing(request.query().trim());
    Timestamp now = Timestamp.from(Instant.now(clock));
    String sql = MEMBER + " WHERE (a.nickname ILIKE ? OR c.email::text ILIKE ?)";
    List<Object> arguments = new ArrayList<>(List.of(now, text, text));
    if (request.suspendedOnly()) {
      sql +=
          " AND c.role = 'MEMBER' AND NOT c.enabled"
              + " AND (c.suspended_until IS NULL OR c.suspended_until > ?)";
      arguments.add(now);
    }
    if (request.cursor() != null && !firstPage) {
      PageCursor position = PageCursor.decode(request.cursor());
      sql += " AND (a.created_at, a.id) < (?, ?)";
      arguments.add(Timestamp.from(position.createdAt()));
      arguments.add(position.id());
    }
    List<Member> found =
        jdbc.query(
            sql + " ORDER BY a.created_at DESC, a.id DESC LIMIT " + (LIMIT + 1),
            (row, index) -> member(row),
            arguments.toArray());
    if (found.size() <= LIMIT) return new MemberPage(found, null);
    List<Member> page = found.subList(0, LIMIT);
    return new MemberPage(
        page, new PageCursor(page.getLast().joinedAt(), page.getLast().id()).encode());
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
            "SELECT kind, id, title, path, hidden, created_at FROM moderated_item"
                + " WHERE author_id = ? AND kind <> 'COMMENT'"
                + " ORDER BY created_at DESC, id DESC LIMIT "
                + LIMIT,
            (row, index) ->
                new Post(
                    row.getString("kind"),
                    row.getObject("id", UUID.class),
                    row.getString("title"),
                    row.getString("path"),
                    row.getBoolean("hidden"),
                    row.getTimestamp("created_at").toInstant()),
            id);
    List<Report> reports =
        jdbc.query(
            "SELECT r.id, r.target_type, r.reason, r.status, r.created_at"
                + " FROM trust_report r WHERE EXISTS (SELECT 1 FROM moderated_item i"
                + " WHERE i.author_id = ? AND i.kind = r.target_type AND i.id = r.target_id)"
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
            id, id);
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
    Timestamp deletedAt = row.getTimestamp("deleted_at");
    return new Member(
        row.getObject("id", UUID.class),
        row.getString("nickname"),
        row.getString("email"),
        row.getString("role"),
        row.getTimestamp("created_at").toInstant(),
        suspended,
        !suspended || until == null ? null : until.toInstant(),
        suspended ? row.getString("suspension_reason") : null,
        deletedAt == null ? null : deletedAt.toInstant());
  }

  record SearchRequest(
      @Size(max = 320) String query,
      boolean suspendedOnly,
      @Nullable @Size(max = 200) String cursor) {
    SearchRequest {
      query = query == null ? "" : query;
    }
  }

  record MemberPage(List<Member> items, @Nullable String nextCursor) {}

  record Member(
      UUID id,
      String nickname,
      @Nullable String email,
      String role,
      Instant joinedAt,
      boolean suspended,
      @Nullable Instant suspendedUntil,
      @Nullable String suspensionReason,
      @Nullable Instant deletedAt) {}

  record Post(
      String kind, UUID id, String title, String path, boolean hidden, Instant createdAt) {}

  record Report(UUID id, String targetType, String reason, String status, Instant createdAt) {}

  record Action(
      UUID id, String targetType, String action, @Nullable String reason, Instant createdAt) {}

  record Detail(Member member, List<Post> posts, List<Report> reports, List<Action> actions) {}
}
