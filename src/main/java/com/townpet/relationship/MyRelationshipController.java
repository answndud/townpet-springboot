package com.townpet.relationship;

import com.townpet.common.CurrentMember;
import com.townpet.common.MemberOnly;
import com.townpet.common.PageCursor;
import com.townpet.member.api.MemberDirectory;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Whom the signed-in member follows or has blocked, so that they can undo it. */
@RestController
class MyRelationshipController {
  private static final String FOLLOWED =
      "SELECT id, followed_member_id AS member_id, created_at FROM relationship_follow WHERE follower_member_id = ?";
  private static final String BLOCKED =
      "SELECT id, blocked_member_id AS member_id, created_at FROM relationship_block WHERE blocker_member_id = ?";

  private final JdbcTemplate jdbc;
  private final MemberDirectory members;

  MyRelationshipController(JdbcTemplate jdbc, MemberDirectory members) {
    this.jdbc = jdbc;
    this.members = members;
  }

  @GetMapping("/api/v1/members/me/relationships")
  @MemberOnly
  Page list(
      @CurrentMember UUID member,
      @RequestParam(defaultValue = "false") boolean blocked,
      @RequestParam(required = false) @Nullable String cursor,
      @RequestParam(defaultValue = "50") int limit) {
    PageCursor.requireLimit(limit, 100);
    String sql = blocked ? BLOCKED : FOLLOWED;
    List<Object> arguments = new ArrayList<>(List.of(member));
    if (cursor != null && !cursor.isBlank()) {
      PageCursor position = PageCursor.decode(cursor);
      sql += " AND (created_at, id) < (?, ?)";
      arguments.add(Timestamp.from(position.createdAt()));
      arguments.add(position.id());
    }
    arguments.add(limit + 1);
    List<Row> rows =
        jdbc.query(
            sql + " ORDER BY created_at DESC, id DESC LIMIT ?",
            (rs, index) ->
                new Row(
                    rs.getObject("id", UUID.class),
                    rs.getObject("member_id", UUID.class),
                    rs.getTimestamp("created_at").toInstant()),
            arguments.toArray());
    List<Row> page = rows.size() > limit ? rows.subList(0, limit) : rows;
    Map<UUID, String> nicknames = members.nicknames(page.stream().map(Row::memberId).toList());
    return new Page(
        page.stream()
            .map(
                row ->
                    new Item(
                        row.memberId(),
                        nicknames.getOrDefault(row.memberId(), "회원"),
                        row.createdAt()))
            .toList(),
        rows.size() > limit
            ? new PageCursor(page.getLast().createdAt(), page.getLast().id()).encode()
            : null);
  }

  private record Row(UUID id, UUID memberId, Instant createdAt) {}

  record Page(List<Item> items, @Nullable String nextCursor) {}

  record Item(UUID memberId, String nickname, Instant createdAt) {}
}
