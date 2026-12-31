package com.townpet.operations;

import com.townpet.common.PageCursor;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** What was written last on every board and is still up. */
@RestController
@PreAuthorize("hasRole('MODERATOR')")
class AdminRecentController {
  enum Show {
    ALL(""),
    POSTS(" AND i.kind <> 'COMMENT'"),
    COMMENTS(" AND i.kind = 'COMMENT'");

    private final String condition;

    Show(String condition) {
      this.condition = condition;
    }
  }

  private final JdbcTemplate jdbc;

  AdminRecentController(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @GetMapping("/api/admin/recent")
  Page list(
      @RequestParam(defaultValue = "ALL") Show show,
      @RequestParam(required = false) @Nullable String cursor,
      @RequestParam(defaultValue = "50") int limit) {
    PageCursor.requireLimit(limit, 100);
    String sql =
        "SELECT i.kind, i.id, i.author_id, a.nickname, i.title, i.path, i.created_at"
            + " FROM moderated_item i LEFT JOIN member_account a ON a.id = i.author_id"
            + " WHERE NOT i.hidden"
            + show.condition;
    List<Object> arguments = new ArrayList<>();
    if (cursor != null && !cursor.isBlank()) {
      PageCursor position = PageCursor.decode(cursor);
      sql += " AND (i.created_at, i.id) < (?, ?)";
      arguments.add(Timestamp.from(position.createdAt()));
      arguments.add(position.id());
    }
    arguments.add(limit + 1);
    List<Item> found =
        jdbc.query(
            sql + " ORDER BY i.created_at DESC, i.id DESC LIMIT ?",
            (row, index) ->
                new Item(
                    row.getString("kind"),
                    row.getObject("id", UUID.class),
                    row.getObject("author_id", UUID.class),
                    row.getString("nickname"),
                    row.getString("title"),
                    row.getString("path"),
                    row.getTimestamp("created_at").toInstant()),
            arguments.toArray());
    if (found.size() <= limit) return new Page(found, null);
    List<Item> page = found.subList(0, limit);
    return new Page(
        page, new PageCursor(page.getLast().createdAt(), page.getLast().id()).encode());
  }

  record Page(List<Item> items, @Nullable String nextCursor) {}

  /** The author is null for a guest. */
  record Item(
      String kind,
      UUID id,
      @Nullable UUID authorMemberId,
      @Nullable String authorNickname,
      String title,
      String path,
      Instant createdAt) {}
}
