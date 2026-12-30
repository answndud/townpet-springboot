package com.townpet.operations;

import com.townpet.common.CurrentMember;
import com.townpet.common.UuidV7;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Notices of the operators. Taking one down keeps it, so it can be put back. */
@RestController
class NoticeController {
  private static final String SELECT =
      "SELECT id, title, body, pinned, published, created_at, updated_at FROM notice";

  private final JdbcTemplate jdbc;
  private final Clock clock;

  NoticeController(JdbcTemplate jdbc, Clock clock) {
    this.jdbc = jdbc;
    this.clock = clock;
  }

  @GetMapping("/api/v1/notices")
  List<Notice> published(@RequestParam(defaultValue = "false") boolean pinned) {
    return jdbc.query(
        SELECT
            + " WHERE published"
            + (pinned ? " AND pinned" : "")
            + " ORDER BY created_at DESC, id DESC LIMIT "
            + (pinned ? 3 : 100),
        (rs, row) -> notice(rs));
  }

  @GetMapping("/api/v1/notices/{id}")
  Notice get(@PathVariable UUID id) {
    return jdbc.query(SELECT + " WHERE published AND id = ?", (rs, row) -> notice(rs), id).stream()
        .findFirst()
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
  }

  @GetMapping("/api/admin/notices")
  List<Notice> all() {
    return jdbc.query(
        SELECT + " ORDER BY created_at DESC, id DESC LIMIT 100", (rs, row) -> notice(rs));
  }

  @PostMapping("/api/admin/notices")
  @ResponseStatus(HttpStatus.CREATED)
  List<Notice> create(@CurrentMember UUID moderator, @Valid @RequestBody NoticeRequest request) {
    Timestamp now = Timestamp.from(Instant.now(clock));
    jdbc.update(
        "INSERT INTO notice (id, title, body, pinned, published, created_at, updated_at, updated_by)"
            + " VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
        UuidV7.randomUuid(),
        request.title().trim(),
        request.body().trim(),
        request.pinned(),
        request.published(),
        now,
        now,
        moderator);
    return all();
  }

  @PutMapping("/api/admin/notices/{id}")
  List<Notice> update(
      @CurrentMember UUID moderator,
      @PathVariable UUID id,
      @Valid @RequestBody NoticeRequest request) {
    int updated =
        jdbc.update(
            "UPDATE notice SET title = ?, body = ?, pinned = ?, published = ?, updated_at = ?,"
                + " updated_by = ? WHERE id = ?",
            request.title().trim(),
            request.body().trim(),
            request.pinned(),
            request.published(),
            Timestamp.from(Instant.now(clock)),
            moderator,
            id);
    if (updated == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    return all();
  }

  private static Notice notice(ResultSet rs) throws SQLException {
    return new Notice(
        rs.getObject("id", UUID.class),
        rs.getString("title"),
        rs.getString("body"),
        rs.getBoolean("pinned"),
        rs.getBoolean("published"),
        rs.getTimestamp("created_at").toInstant(),
        rs.getTimestamp("updated_at").toInstant());
  }

  record NoticeRequest(
      @NotBlank @Size(max = 120) String title,
      @NotBlank @Size(max = 10000) String body,
      @NotNull Boolean pinned,
      @NotNull Boolean published) {}

  record Notice(
      UUID id,
      String title,
      String body,
      boolean pinned,
      boolean published,
      Instant createdAt,
      Instant updatedAt) {}
}
